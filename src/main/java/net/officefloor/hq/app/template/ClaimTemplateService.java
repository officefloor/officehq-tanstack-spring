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

/** The claim templates on each sheet, and the claims made from them. */
@Service
public class ClaimTemplateService {

    private final ClaimTemplateRepository templates;
    private final ClaimService claims;
    private final SheetService sheets;
    private final Audit audit;

    public ClaimTemplateService(ClaimTemplateRepository templates, ClaimService claims, SheetService sheets,
            Audit audit) {
        this.templates = templates;
        this.claims = claims;
        this.sheets = sheets;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<ClaimTemplate> list(String sheetId) {
        return templates.findBySheetIdOrderByNameAsc(sheetId);
    }

    /** Save a template under its (trimmed) name, replacing one already saved under it. A blank name,
     *  or an amount the claim form would refuse (negative: a template corrects nothing; or with more
     *  than two decimals), is refused. Audited as TEMPLATE_SAVED. */
    @Transactional
    public ClaimTemplate save(String sheetId, String user, String name, BigDecimal amount, String note) {
        sheets.lock(sheetId, user);
        String key = name == null ? "" : name.trim();
        if (key.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A template needs a name");
        }
        if (amount == null || amount.signum() < 0 || amount.stripTrailingZeros().scale() > 2) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A template's amount is 0 or more, with up to two decimals");
        }
        BigDecimal money = amount.setScale(2, RoundingMode.UNNECESSARY);
        String text = note == null ? "" : note;
        ClaimTemplate template = templates.findBySheetIdAndName(sheetId, key)
                .map(t -> {
                    t.replace(money, text);
                    return t;
                })
                .orElseGet(() -> new ClaimTemplate(sheetId, key, money, text));
        ClaimTemplate saved = templates.saveAndFlush(template);
        audit.recordOnCommit("TEMPLATE_SAVED sheet=" + sheetId + " by=" + user + " name=" + key
                + " amount=" + money.toPlainString() + " note=" + text);
        return saved;
    }

    /** Add a DRAFT claim for a person with the template's amount and note as they are now, dated as
     *  a claim with no date, by every rule of the claim form. An unknown template is refused (404). */
    @Transactional
    public Claim addClaim(String sheetId, String user, long personId, String name) {
        String key = name == null ? "" : name.trim();
        ClaimTemplate t = templates.findBySheetIdAndName(sheetId, key)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such template"));
        return claims.add(sheetId, user, personId, t.getAmount(), null, t.getNote(), null, null, null);
    }
}
