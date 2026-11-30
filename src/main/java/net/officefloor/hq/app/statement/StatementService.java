package net.officefloor.hq.app.statement;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.Audit;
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

@Service
public class StatementService {

    /** A person's statements: how many were taken, and the last one (null when none). */
    public record Summary(Long personId, int count, Statement last) {
    }

    private final StatementRepository statements;
    private final ClaimRepository claims;
    private final ClaimService claimService;
    private final PersonRepository people;
    private final RateRepository rates;
    private final SheetService sheets;
    private final Audit audit;

    public StatementService(StatementRepository statements, ClaimRepository claims, ClaimService claimService,
            PersonRepository people, RateRepository rates, SheetService sheets, Audit audit) {
        this.statements = statements;
        this.claims = claims;
        this.claimService = claimService;
        this.people = people;
        this.rates = rates;
        this.sheets = sheets;
        this.audit = audit;
    }

    /** Each person's statement summary, for those with any. */
    @Transactional(readOnly = true)
    public List<Summary> list(String sheetId) {
        sheets.today(sheetId); // refuses a sheet never loaded
        Map<Long, Summary> byPerson = new LinkedHashMap<>();
        for (Statement s : statements.findBySheetIdOrderByIdAsc(sheetId)) {
            Summary was = byPerson.get(s.getPersonId());
            byPerson.put(s.getPersonId(), new Summary(s.getPersonId(), was == null ? 1 : was.count() + 1, s));
        }
        return List.copyOf(byPerson.values());
    }

    /**
     * Take a statement for the person: record their due-total now, bind each of their counting claims
     * to the figure it shows now, and release the rest (live again).
     */
    @Transactional
    public Statement take(String sheetId, String user, Long personId) {
        LocalDate today = sheets.today(sheetId);
        Person person = people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, personId));
        String grade = person.getGrade();
        List<Claim> mine = claims.findBySheetIdAndPersonIdOrderByIdDesc(sheetId, personId);

        BigDecimal dueTotal = dueTotal(sheetId, grade, today, mine);
        int counted = 0;
        for (Claim claim : mine) {
            if (claim.getStatus().counts()) {
                claim.bind(claimService.figure(sheetId, grade, claim));
                counted++;
            } else {
                claim.unbind();
            }
        }
        claims.flush();
        String by = user.trim();
        Statement statement = statements.saveAndFlush(new Statement(sheetId, personId, dueTotal, counted, today, by));
        audit.change("STATEMENT", sheetId, user, "name=" + person.getName(),
                "due-total=" + (dueTotal == null ? "n/a" : dueTotal.toPlainString()), "claims=" + counted);
        return statement;
    }

    /**
     * The person's due-total as the sheet shows it: the sum of their counting claims' figures — a
     * fixed (settled or stated) figure always, a live one only when the grade has a rate on the
     * sheet's today. Null (n/a) when the grade has no rate today and no fixed figure counts.
     */
    private BigDecimal dueTotal(String sheetId, String grade, LocalDate today, List<Claim> mine) {
        boolean rated = rates.findInForce(sheetId, grade, today).isPresent();
        boolean any = rated;
        BigDecimal sum = BigDecimal.ZERO.setScale(2);
        for (Claim claim : mine) {
            if (!claim.getStatus().counts()) {
                continue;
            }
            BigDecimal fixed = claim.getSettledDue() != null ? claim.getSettledDue()
                    : claim.isStated() ? claim.getStatedDue() : null;
            if (fixed != null) {
                sum = sum.add(fixed);
                any = true;
            } else if (rated && !claim.isStated()) {
                BigDecimal live = claimService.liveDue(sheetId, grade, claim);
                if (live != null) {
                    sum = sum.add(live);
                }
            }
        }
        return any ? sum.setScale(2) : null;
    }
}
