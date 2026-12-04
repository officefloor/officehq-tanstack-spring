package net.officefloor.hq.app.template;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimService;
import net.officefloor.hq.app.sheet.SheetRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * A sheet's claim templates, and adding a claim from one: a DRAFT claim with the template's amount
 * and note as they are at that moment, undated (so dated as the claim form dates a claim with no
 * date), held to every rule of the claim form.
 */
@Service
public class ClaimTemplateService {

    private final ClaimTemplateRepository templates;
    private final SheetService sheets;
    private final SheetRepository sheetRows;
    private final ClaimService claims;
    private final Audit audit;

    public ClaimTemplateService(ClaimTemplateRepository templates, SheetService sheets, SheetRepository sheetRows,
            ClaimService claims, Audit audit) {
        this.templates = templates;
        this.sheets = sheets;
        this.sheetRows = sheetRows;
        this.claims = claims;
        this.audit = audit;
    }

    @Transactional
    public List<ClaimTemplate> list(String sheetId, String user) {
        sheets.load(sheetId, user);
        return templates.findBySheetIdOrderByNameAsc(sheetId);
    }

    /**
     * Save a template (name trimmed); saving a name again replaces it. Refused (422) for a blank name
     * or an amount the claim form would refuse without a correction (negative, or over two decimals).
     */
    @Transactional
    public ClaimTemplate save(String sheetId, String user, String name, BigDecimal amount, String note) {
        String key = name == null ? "" : name.trim();
        if (key.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, "A template needs a name.");
        }
        if (key.length() > 200) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, "The template name is too long.");
        }
        if (amount == null || amount.signum() < 0 || amount.stripTrailingZeros().scale() > 2) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT,
                    "A template's amount has up to two decimals and is not negative.");
        }
        BigDecimal money = amount.setScale(2, RoundingMode.UNNECESSARY);
        String text = note == null ? "" : note;
        sheets.load(sheetId, user);
        sheetRows.lockById(sheetId);
        ClaimTemplate template = templates.findBySheetIdAndName(sheetId, key)
                .map(t -> {
                    t.replace(money, text);
                    return t;
                })
                .orElseGet(() -> new ClaimTemplate(sheetId, key, money, text));
        ClaimTemplate saved = templates.saveAndFlush(template);
        audit.change("TEMPLATE_SAVED", sheetId, user, "name=" + saved.getName(),
                "amount=" + saved.getAmount().toPlainString(), "note=" + saved.getNote());
        return saved;
    }

    /** Add a DRAFT claim for the person from the named template (404 when there is no such template). */
    @Transactional
    public Claim addClaim(String sheetId, String user, long personId, String name) {
        String key = name == null ? "" : name.trim();
        sheets.load(sheetId, user);
        ClaimTemplate template = templates.findBySheetIdAndName(sheetId, key)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such template"));
        return claims.add(sheetId, user, personId, template.getAmount(), null, template.getNote(), null, null, null);
    }
}
