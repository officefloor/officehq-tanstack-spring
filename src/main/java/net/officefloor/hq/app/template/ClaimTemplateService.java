package net.officefloor.hq.app.template;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimService;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * The sheet's claim templates. A template is saved by name (saving a name again replaces it); a
 * claim made from one is a DRAFT claim with the template's amount and note as they are then, dated
 * as a claim with no date is, under every rule of the claim form.
 */
@Service
public class ClaimTemplateService {

    private final ClaimTemplateRepository templates;
    private final SheetService sheets;
    private final ClaimService claims;
    private final Audit audit;

    public ClaimTemplateService(ClaimTemplateRepository templates, SheetService sheets, ClaimService claims,
            Audit audit) {
        this.templates = templates;
        this.sheets = sheets;
        this.claims = claims;
        this.audit = audit;
    }

    /** A sheet's templates, by name. */
    @Transactional(readOnly = true)
    public List<ClaimTemplate> list(String sheetId) {
        return templates.findBySheetIdOrderByNameAsc(sheetId);
    }

    /**
     * Save a template (name trimmed; a blank name is refused, 409), replacing one already saved under
     * the name. The amount is one the claim form takes without a correction (not negative).
     */
    @Transactional
    public ClaimTemplate save(String sheetId, String name, BigDecimal amount, String note, String by) {
        String n = name == null ? "" : name.trim();
        if (n.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a template needs a name");
        }
        if (amount.signum() < 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a template's amount cannot be negative");
        }
        String text = note == null ? "" : note.trim();
        sheets.load(sheetId);
        ClaimTemplate t = templates.findBySheetIdAndName(sheetId, n).orElse(null);
        if (t == null) {
            t = new ClaimTemplate(sheetId, n, amount, text);
        } else {
            t.replace(amount, text);
        }
        ClaimTemplate saved = templates.saveAndFlush(t);
        audit.change("TEMPLATE_SAVED", sheetId, by, "name", n,
                "amount", amount.setScale(2, RoundingMode.UNNECESSARY).toPlainString(), "note", text);
        return saved;
    }

    /** Add a DRAFT claim to a person from a template (by name; one not on the sheet is refused, 409). */
    @Transactional
    public Claim addClaim(String sheetId, Long personId, String name, String by) {
        String n = name == null ? "" : name.trim();
        ClaimTemplate t = templates.findBySheetIdAndName(sheetId, n)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "no such template"));
        return claims.add(sheetId, personId, t.getAmount(), null, t.getNote(), by);
    }
}
