package net.officefloor.hq.app.claims;

import java.math.BigDecimal;
import java.util.List;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** The sheet's claim templates, and the DRAFT claims made from them. */
@Service
public class ClaimTemplateService {

    private final ClaimTemplateRepository templates;
    private final ClaimService claims;
    private final SheetService sheets;
    private final ApplicationEventPublisher events;

    public ClaimTemplateService(ClaimTemplateRepository templates, ClaimService claims, SheetService sheets,
                                ApplicationEventPublisher events) {
        this.templates = templates;
        this.claims = claims;
        this.sheets = sheets;
        this.events = events;
    }

    /** The sheet's templates, by name. */
    @Transactional(readOnly = true)
    public List<ClaimTemplate> list(String sheetId) {
        return templates.findBySheetIdOrderByNameAsc(sheetId);
    }

    /** Save a template (its name trimmed), replacing one of the same name; refused (400, nothing written) when the
     *  name is blank. The amount is checked by the form: 0.00 or more, up to two decimals. */
    @Transactional
    public ClaimTemplate save(String sheetId, String user, String name, BigDecimal amount, String note) {
        String trimmed = name == null ? "" : name.trim();
        if (trimmed.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a template needs a name");
        sheets.load(sheetId, user);
        sheets.lock(sheetId);
        String text = note == null ? "" : note;
        ClaimTemplate t = templates.findBySheetIdAndName(sheetId, trimmed)
                .map(existing -> {
                    existing.replace(amount, text);
                    return existing;
                })
                .orElseGet(() -> new ClaimTemplate(sheetId, trimmed, amount, text));
        ClaimTemplate saved = templates.saveAndFlush(t);
        events.publishEvent(TemplateChanged.saved(user, saved));
        return saved;
    }

    /** Add a DRAFT claim to a person with the named template's amount and note as they are now, dated like a claim
     *  with no date, by every rule of the claim form. Refused (404) when the sheet has no template of that name. */
    @Transactional
    public Claim claimFrom(String sheetId, String user, long personId, String name) {
        String trimmed = name == null ? "" : name.trim();
        ClaimTemplate t = templates.findBySheetIdAndName(sheetId, trimmed)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such template"));
        return claims.add(sheetId, user, personId, t.getAmount(), null, t.getNote(), null, null);
    }
}
