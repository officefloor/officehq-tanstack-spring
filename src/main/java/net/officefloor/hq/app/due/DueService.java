package net.officefloor.hq.app.due;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimService;
import net.officefloor.hq.app.person.Grade;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonService;
import net.officefloor.hq.app.rate.RateService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * What is due at the rate of each person's grade. A claim's due is its amount times the grade's
 * rate in force on the claim's date, divided by 100; a person's due-total is their claimed times
 * the grade's rate in force on the sheet's today, divided by 100; both rounded half up (away from
 * zero) to two decimals. Where no rate applies (none set, or the date is before every from-date)
 * the claim's due or the person's due-total is unknown (null), and the sheet's due-total skips it. Only OPEN and
 * SETTLED claims count toward a person's claimed; every claim still shows its own due. A settled
 * claim's due is fixed when it is settled and later rates do not change it; a person's due-total
 * stays their claimed at the current rate.
 */
@Service
public class DueService {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    /** Due by claim id and due-total by person id (null where the grade has no rate). */
    public record Dues(Map<Long, BigDecimal> claims, Map<Long, BigDecimal> people, BigDecimal total) {
    }

    private final PersonService people;
    private final ClaimService claims;
    private final RateService rates;

    public DueService(PersonService people, ClaimService claims, RateService rates) {
        this.people = people;
        this.claims = claims;
        this.rates = rates;
    }

    @Transactional(readOnly = true)
    public Dues dues(String sheet) {
        Map<Grade, BigDecimal> rateOf = rates.current(sheet);
        RateService.Rates dated = rates.rates(sheet);
        Map<Long, Grade> gradeOf = new HashMap<>();
        Map<Long, BigDecimal> peopleDue = new LinkedHashMap<>();
        Map<Long, BigDecimal> claimed = claims.summary(sheet).claimed();
        BigDecimal total = BigDecimal.ZERO.setScale(2);
        for (Person p : people.list(sheet)) {
            BigDecimal rate = rateOf.get(p.getGrade());
            gradeOf.put(p.getId(), p.getGrade());
            BigDecimal due = due(claimed.getOrDefault(p.getId(), BigDecimal.ZERO), rate);
            peopleDue.put(p.getId(), due);
            if (due != null) {
                total = total.add(due);
            }
        }
        Map<Long, BigDecimal> claimDue = new LinkedHashMap<>();
        for (Claim c : claims.list(sheet)) {
            BigDecimal fixed = c.getSettledDue();
            claimDue.put(c.getId(), fixed != null ? fixed : due(c.getAmount(), dated.on(gradeOf.get(c.getPersonId()), c.getDate())));
        }
        return new Dues(claimDue, peopleDue, total);
    }

    /** amount * rate / 100, rounded half up to two decimals; null when there is no rate. */
    public static BigDecimal due(BigDecimal amount, BigDecimal rate) {
        if (rate == null) {
            return null;
        }
        return amount.multiply(rate).divide(HUNDRED).setScale(2, RoundingMode.HALF_UP);
    }
}
