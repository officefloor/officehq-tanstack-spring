package net.officefloor.hq.app.templates;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.claims.Claim;
import net.officefloor.hq.app.claims.ClaimRequest;
import net.officefloor.hq.app.claims.ClaimService;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * The sheet's claim templates. Saving a name again replaces that template. A claim made from a
 * template is a DRAFT with the template's amount and note at that moment, undated (so dated as the
 * claim form dates a claim with no date), under every rule of the claim form.
 */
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
    public List<TemplateView> views(String sheetId) {
        return templates.findBySheetIdOrderByNameAsc(sheetId).stream().map(TemplateView::of).toList();
    }

    @Transactional
    public ClaimTemplate save(String sheetId, String user, TemplateRequest request) {
        String name = request.name().strip();
        if (name.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a template needs a name");
        }
        BigDecimal amount = new BigDecimal(request.amount().strip()).setScale(2, RoundingMode.UNNECESSARY);
        String note = request.note() == null ? "" : request.note().strip();
        // the sheet stays locked until this transaction ends, so saves of one name are one at a time
        sheets.lock(sheetId);
        ClaimTemplate template = templates.findBySheetIdAndName(sheetId, name)
                .orElseGet(() -> new ClaimTemplate(sheetId, name, amount, note));
        template.set(amount, note);
        ClaimTemplate saved = templates.saveAndFlush(template);
        audit.recordOnCommit("TEMPLATE_SAVED sheet=" + sheetId + " by=" + user + " name=" + saved.getName()
                + " amount=" + saved.getAmount().toPlainString() + " note=" + saved.getNote());
        return saved;
    }

    /** Adds a claim for the person from the named template (404 when there is none). */
    @Transactional
    public Claim addClaim(String sheetId, String user, long personId, String name) {
        String key = name == null ? "" : name.strip();
        ClaimTemplate template = templates.findBySheetIdAndName(sheetId, key)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such template"));
        return claims.add(sheetId, user, personId,
                new ClaimRequest(template.getAmount().toPlainString(), "", template.getNote(), null));
    }
}
