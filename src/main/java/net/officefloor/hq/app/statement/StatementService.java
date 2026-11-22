package net.officefloor.hq.app.statement;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimRepository;
import net.officefloor.hq.app.claim.ClaimStatus;
import net.officefloor.hq.app.due.DueService;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonNotFoundException;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Statements: taking one records the person's due-total at that moment and binds each of their
 * claims that counts to the figure it has then; their claims that do not count are freed (live
 * again). A bound claim keeps its figure until the person's next statement.
 */
@Service
public class StatementService {

    /** A person's statements: how many, and the last one's due-total (null where n/a) and date. */
    public record Summary(int count, BigDecimal lastDueTotal, LocalDate lastDate) {
    }

    private final StatementRepository statements;
    private final ClaimRepository claims;
    private final PersonRepository people;
    private final SheetService sheets;
    private final DueService dues;
    private final Audit audit;

    public StatementService(StatementRepository statements, ClaimRepository claims, PersonRepository people,
            SheetService sheets, DueService dues, Audit audit) {
        this.statements = statements;
        this.claims = claims;
        this.people = people;
        this.sheets = sheets;
        this.dues = dues;
        this.audit = audit;
    }

    /** Each person's statement summary, by person id; a person with none is left out. */
    @Transactional(readOnly = true)
    public Map<Long, Summary> summaries(String sheet) {
        sheets.today(sheet); // refuses an unknown sheet
        Map<Long, Summary> out = new LinkedHashMap<>();
        for (Statement s : statements.findBySheetIdOrderByIdAsc(sheet)) {
            int had = out.containsKey(s.getPersonId()) ? out.get(s.getPersonId()).count() : 0;
            out.put(s.getPersonId(), new Summary(had + 1, s.getDueTotal(), s.getTakenOn()));
        }
        return out;
    }

    /** Takes a statement for the person, writing STATEMENT. */
    @Transactional
    public Statement take(String sheet, String user, Long personId) {
        // Lock the sheet so statements and figures taken at once do not interleave.
        sheets.lock(sheet);
        Person person = people.findByIdAndSheetId(personId, sheet)
                .orElseThrow(() -> new PersonNotFoundException(sheet, personId));
        LocalDate today = sheets.today(sheet);
        DueService.Dues now = dues.dues(sheet);
        BigDecimal dueTotal = now.people().get(personId);
        int counted = 0;
        for (Claim c : claims.findBySheetIdAndPersonId(sheet, personId)) {
            // While the person is on hold their OPEN claims do not count, so a statement leaves them live.
            boolean counts = c.getStatus().counts()
                    && !(person.isHeld() && c.getStatus() == ClaimStatus.OPEN);
            if (counts) {
                // A statement binds the figure under the late charge, never the charge itself.
                c.bindToStatement(now.figures().get(c.getId()));
                counted++;
            } else {
                c.unbindFromStatement();
            }
        }
        claims.flush();
        Statement statement = statements.saveAndFlush(
                new Statement(sheet, personId, dueTotal, counted, today, user.strip()));
        audit.recordOnCommit("STATEMENT sheet=" + sheet + " by=" + user.strip() + " name=" + person.getName()
                + " due-total=" + (dueTotal == null ? "n/a" : dueTotal.setScale(2).toPlainString())
                + " claims=" + counted);
        return statement;
    }
}
