package net.officefloor.hq.app.template;

import java.math.BigDecimal;
import java.util.List;
import java.util.regex.Pattern;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.access.ViewerGuard;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimService;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ClaimTemplateService {

    /** The claim form's amount without a correction: 0.00 or more, up to two decimals. */
    private static final Pattern AMOUNT = Pattern.compile("\\s*\\d{1,15}(\\.\\d{1,2})?\\s*");

    private final ClaimTemplateRepository templates;
    private final ClaimService claims;
    private final SheetService sheets;
    private final ViewerGuard viewers;
    private final Audit audit;

    public ClaimTemplateService(ClaimTemplateRepository templates, ClaimService claims, SheetService sheets,
            ViewerGuard viewers, Audit audit) {
        this.templates = templates;
        this.claims = claims;
        this.sheets = sheets;
        this.viewers = viewers;
        this.audit = audit;
    }

    /** The sheet's templates, by name. */
    @Transactional(readOnly = true)
    public List<ClaimTemplate> list(String sheetId) {
        sheets.today(sheetId); // refuses a sheet never loaded
        return templates.findBySheetIdOrderByNameAsc(sheetId);
    }

    /** Save a template (its name trimmed); saving a name again replaces that template. */
    @Transactional
    public ClaimTemplate save(String sheetId, String user, String name, String amount, String note) {
        viewers.requireEditor(sheetId, user);
        sheets.today(sheetId);
        String n = name == null ? "" : name.trim();
        if (n.isEmpty()) {
            throw new InvalidTemplateException("A template's name cannot be blank");
        }
        if (amount == null || !AMOUNT.matcher(amount).matches()) {
            throw new InvalidTemplateException("Not an amount of 0.00 or more with up to two decimals: " + amount);
        }
        BigDecimal a = new BigDecimal(amount.trim()).setScale(2);
        String text = note == null ? "" : note;
        ClaimTemplate template = templates.findBySheetIdAndName(sheetId, n).orElse(null);
        if (template == null) {
            template = new ClaimTemplate(sheetId, n, a, text);
        } else {
            template.replace(a, text);
        }
        try {
            template = templates.saveAndFlush(template);
        } catch (DataIntegrityViolationException raced) {
            throw new InvalidTemplateException(n + " was saved by someone else at the same time");
        }
        audit.change("TEMPLATE_SAVED", sheetId, user,
                "name=" + n, "amount=" + a.toPlainString(), "note=" + text);
        return template;
    }

    /** Add a DRAFT claim for the person with the template's amount and note as they are now, undated
     *  (so dated as the claim form dates a claim with no date), by every rule of the claim form. */
    @Transactional
    public Claim addClaim(String sheetId, String user, Long personId, String name) {
        viewers.requireEditor(sheetId, user);
        String n = name == null ? "" : name.trim();
        ClaimTemplate template = templates.findBySheetIdAndName(sheetId, n)
                .orElseThrow(() -> new TemplateNotFoundException(n));
        return claims.add(sheetId, user, personId, template.getAmount(), null, template.getNote(), null, null);
    }
}
