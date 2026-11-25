package net.officefloor.hq.app.template;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimService;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Keeps the sheet's claim templates, one per (trimmed) name: saving a name again replaces it. A
 * claim made from a template is a DRAFT with the template's amount and note at that moment, dated
 * like a claim with no date, added by every rule of the claim form.
 */
@Service
public class ClaimTemplateService {

    private final ClaimTemplateRepository templates;
    private final SheetService sheets;
    private final ClaimService claims;
    private final Audit audit;

    public ClaimTemplateService(ClaimTemplateRepository templates, SheetService sheets, ClaimService claims, Audit audit) {
        this.templates = templates;
        this.sheets = sheets;
        this.claims = claims;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<ClaimTemplate> list(String sheetId) {
        sheets.get(sheetId);
        return templates.findBySheetIdOrderByNameAsc(sheetId);
    }

    /** Saves (or replaces) the template of that name, and writes TEMPLATE_SAVED. */
    @Transactional
    public ClaimTemplate save(String sheetId, String user, String name, BigDecimal amount, String note) {
        sheets.lock(sheetId);
        String key = name.strip();
        ClaimTemplate template = templates.findBySheetIdAndName(sheetId, key)
                .orElseGet(() -> new ClaimTemplate(sheetId, key));
        template.setAmount(amount.setScale(2, RoundingMode.UNNECESSARY));
        template.setNote(note == null ? "" : note.strip());
        ClaimTemplate saved = templates.saveAndFlush(template);
        audit.recordOnCommit("TEMPLATE_SAVED sheet=" + sheetId + " by=" + user.strip() + " name=" + key
                + " amount=" + saved.getAmount().toPlainString() + " note=" + saved.getNote());
        return saved;
    }

    /** Adds a claim to the person from the named template, as the claim form would with no date. */
    @Transactional
    public Claim addClaim(String sheetId, String user, Long personId, String name) {
        String key = name.strip();
        ClaimTemplate template = templates.findBySheetIdAndName(sheetId, key)
                .orElseThrow(() -> new TemplateNotFoundException(sheetId, key));
        return claims.add(sheetId, user, personId, template.getAmount(), null, template.getNote(), null, null, null);
    }
}
