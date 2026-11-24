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

/** The sheet's claim templates, and adding a claim from one. */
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

    @Transactional
    public List<ClaimTemplate> list(String sheetId, String user) {
        sheets.load(sheetId, user);
        return templates.findBySheetIdOrderByNameAsc(sheetId);
    }

    /** Saves a template under its (trimmed) name, replacing one already saved under it. Refused
     *  (400) for a blank name, and for an amount the claim form would refuse without naming a
     *  claim it corrects: missing, more than two decimals, or negative. */
    @Transactional
    public ClaimTemplate save(String sheetId, String user, String name, BigDecimal amount, String note) {
        String n = name == null ? "" : name.trim();
        if (n.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a template needs a name");
        }
        if (amount == null || amount.stripTrailingZeros().scale() > 2 || amount.signum() < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "a template needs an amount of 0.00 or more with up to two decimals");
        }
        BigDecimal scaled = amount.setScale(2, RoundingMode.UNNECESSARY);
        String text = note == null ? "" : note;
        // Holds the sheet row, so two users saving the same name cannot both add it.
        sheets.lock(sheetId, user);
        ClaimTemplate t = templates.findBySheetIdAndName(sheetId, n).orElse(null);
        if (t == null) {
            t = new ClaimTemplate(sheetId, n, scaled, text);
        } else {
            t.setAmount(scaled);
            t.setNote(text);
        }
        ClaimTemplate saved = templates.saveAndFlush(t);
        audit.recordChange("TEMPLATE_SAVED sheet=" + sheetId + " by=" + user + " name=" + saved.getName()
                + " amount=" + saved.getAmount().setScale(2).toPlainString() + " note=" + saved.getNote());
        return saved;
    }

    /** Adds a DRAFT claim for the person with the named template's amount and note as they are
     *  now, dated as a claim with no date, by every rule of the claim form; 404 for no such template. */
    @Transactional
    public Claim addClaim(String sheetId, String user, long personId, String name) {
        String n = name == null ? "" : name.trim();
        ClaimTemplate t = templates.findBySheetIdAndName(sheetId, n)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such template"));
        return claims.add(sheetId, user, personId, t.getAmount(), null, t.getNote(), null, null, null);
    }
}
