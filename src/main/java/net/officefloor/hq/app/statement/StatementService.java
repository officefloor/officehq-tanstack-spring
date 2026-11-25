package net.officefloor.hq.app.statement;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimRepository;
import net.officefloor.hq.app.claim.ClaimService;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonNotFoundException;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.rate.RateRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Takes statements for the people on a sheet. A statement records the person's due-total at that
 * moment and binds each of their claims that counts to the figure it shows then, until their next
 * statement; their claims that do not count are left unbound (live again).
 */
@Service
public class StatementService {

    /** A person's statements: how many, and the last one's due-total (none: n/a) and date. */
    public record Summary(Long personId, int count, BigDecimal lastDueTotal, LocalDate lastDate) {}

    private final StatementRepository statements;
    private final ClaimRepository claims;
    private final ClaimService claimService;
    private final PersonRepository people;
    private final RateRepository rates;
    private final SheetService sheets;
    private final Audit audit;
    private final RollupService rollup;

    public StatementService(StatementRepository statements, ClaimRepository claims, ClaimService claimService,
                            PersonRepository people, RateRepository rates, SheetService sheets, Audit audit,
                            RollupService rollup) {
        this.statements = statements;
        this.claims = claims;
        this.claimService = claimService;
        this.people = people;
        this.rates = rates;
        this.sheets = sheets;
        this.audit = audit;
        this.rollup = rollup;
    }

    /** Each person with a statement on the sheet, with their statements summed up. */
    @Transactional(readOnly = true)
    public List<Summary> summaries(String sheetId) {
        sheets.get(sheetId);
        Map<Long, Summary> byPerson = new LinkedHashMap<>();
        for (Statement s : statements.findBySheetIdOrderByIdAsc(sheetId)) {
            int had = byPerson.containsKey(s.getPersonId()) ? byPerson.get(s.getPersonId()).count() : 0;
            byPerson.put(s.getPersonId(), new Summary(s.getPersonId(), had + 1, s.getDueTotal(), s.getStatedOn()));
        }
        return List.copyOf(byPerson.values());
    }

    @Transactional
    public Statement take(String sheetId, String user, Long personId) {
        // One change at a time on the sheet, so a claim's status cannot move while it is being bound.
        sheets.lock(sheetId);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Person person = people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, personId));
        LocalDate today = sheets.today(sheetId);
        BigDecimal total = BigDecimal.ZERO.setScale(2);
        boolean anyFixed = false;
        int counted = 0;
        for (Claim claim : claims.findBySheetIdAndPersonIdOrderByIdAsc(sheetId, personId)) {
            if (!claim.countsFor(person, today)) {
                claim.unbind();
                continue;
            }
            BigDecimal figure = claimService.figure(claim, person);
            if (claim.getSettledDue() != null || (claim.isBound() && claim.getStatedDue() != null)) {
                anyFixed = true;
            }
            // The statement binds the figure; the late charge keeps following the sheet's today, but
            // the total recorded is the due shown now, charge included.
            claim.bind(figure);
            counted++;
            if (figure != null) {
                anyFixed = true;
                total = total.add(claimService.due(claim, person));
            }
        }
        // As the screen shows it: n/a when the grade in force today has no rate today and no claim has a figure.
        boolean noRate = rates.inForce(sheetId, person.gradeOn(today), today).isEmpty();
        // Held to the sheet's cap, as the screen shows it.
        BigDecimal dueTotal = sheets.get(sheetId).capped(noRate && !anyFixed ? null : total);
        claims.flush();
        Statement statement = statements.saveAndFlush(
                new Statement(sheetId, personId, dueTotal, today, user.strip()));
        audit.recordOnCommit("STATEMENT sheet=" + sheetId + " by=" + user.strip()
                + " name=" + person.getName()
                + " due-total=" + (dueTotal == null ? "n/a" : dueTotal.toPlainString())
                + " claims=" + counted);
        rollup.recordChanges(sheetId, user, before);
        return statement;
    }
}
