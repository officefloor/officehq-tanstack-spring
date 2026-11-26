package net.officefloor.hq.app.template;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.util.List;
import net.officefloor.hq.app.AuditEvent;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimService;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class ClaimTemplateService {

    private final ClaimTemplateRepository templates;
    private final SheetService sheets;
    private final ClaimService claims;
    private final EntityManager entityManager;
    private final ApplicationEventPublisher events;

    public ClaimTemplateService(ClaimTemplateRepository templates, SheetService sheets, ClaimService claims,
            EntityManager entityManager, ApplicationEventPublisher events) {
        this.templates = templates;
        this.sheets = sheets;
        this.claims = claims;
        this.entityManager = entityManager;
        this.events = events;
    }

    /** The sheet's claim templates, by name. */
    @Transactional(readOnly = true)
    public List<ClaimTemplate> list(String sheetId) {
        sheets.get(sheetId);
        return templates.findBySheetIdOrderByNameAsc(sheetId);
    }

    /**
     * Save a template (its name trimmed); saving a name again replaces that template's amount and note.
     * A blank name, or an amount the claim form would refuse for a claim with no correction (more than
     * two decimals, or negative), is refused.
     */
    @Transactional
    public ClaimTemplate save(String sheetId, String name, BigDecimal amount, String note, String user) {
        String text = name == null ? "" : name.strip();
        if (text.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A template needs a name");
        }
        if (amount.signum() < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "A template's amount cannot be negative: a correction names the claim it corrects");
        }
        String cleanNote = note == null ? "" : note.strip();
        // Lock the sheet so the same name saved twice at once cannot both insert it.
        Sheet sheet = sheets.get(sheetId);
        entityManager.lock(sheet, LockModeType.PESSIMISTIC_WRITE);
        ClaimTemplate t = templates.findBySheetIdAndName(sheetId, text).orElse(null);
        if (t == null) {
            t = new ClaimTemplate(sheetId, text, amount, cleanNote);
        } else {
            t.replace(amount, cleanNote);
        }
        ClaimTemplate saved = templates.saveAndFlush(t);
        events.publishEvent(new AuditEvent("TEMPLATE_SAVED", sheetId, user.strip(), "name=" + text,
                "amount=" + saved.getAmount().setScale(2).toPlainString(), "note=" + cleanNote));
        return saved;
    }

    /**
     * Add a DRAFT claim to a person with the template's amount and note as they are now, dated as a claim
     * given no date, under every rule of the claim form.
     */
    @Transactional
    public Claim addClaim(String sheetId, Long personId, String name, String user) {
        String text = name == null ? "" : name.strip();
        ClaimTemplate t = templates.findBySheetIdAndName(sheetId, text)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such template"));
        return claims.add(sheetId, personId, t.getAmount().setScale(2), null, t.getNote(), null, null, null, user);
    }
}
