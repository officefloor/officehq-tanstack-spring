package net.officefloor.hq.app.claims;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import net.officefloor.hq.app.people.Person;
import net.officefloor.hq.app.rates.RateRepository;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetRepository;
import net.officefloor.hq.app.sheet.SheetSettings;
import org.springframework.stereotype.Component;

/** The figures claims and people show: each claim's due and a person's due-total. */
@Component
public class Dues {

    private final RateRepository rates;
    private final SheetRepository sheets;
    private final ClaimRepository claims;
    private final SheetSettings settings;

    public Dues(RateRepository rates, SheetRepository sheets, ClaimRepository claims, SheetSettings settings) {
        this.settings = settings;
        this.rates = rates;
        this.sheets = sheets;
        this.claims = claims;
    }

    /**
     * How the claim's live figures round: half up when the claim is dated before the sheet's policy
     * date (its today when blank), half to even on or after it. A correction rounds by the date of
     * the claim it corrects.
     */
    public RoundingMode rounding(String sheetId, Claim claim) {
        LocalDate policy = sheets.findById(sheetId).map(Sheet::policyDateInForce).orElse(null);
        if (policy == null) {
            return RoundingMode.HALF_EVEN;
        }
        LocalDate date = claim.getDate();
        if (claim.getCorrects() != null) {
            date = claims.findBySheetIdAndPersonIdAndNumber(sheetId, claim.getPersonId(), claim.getCorrects())
                    .stream().findFirst().map(Claim::getDate).orElse(date);
        }
        return date.isBefore(policy) ? RoundingMode.HALF_UP : RoundingMode.HALF_EVEN;
    }


    /**
     * The claim's rate figure: its amount at the rate of its person's grade in force on the claim's
     * date (a percent), rounded to two decimals as {@link #rounding} says; null (n/a) when no rate
     * applies then. No floor: the floor is applied last, in {@link #shown}.
     */
    public BigDecimal live(String sheetId, Person person, Claim claim) {
        return rates.findInForce(sheetId, person.gradeOn(claim.getDate()), claim.getDate())
                .map(rate -> claim.getAmount().multiply(rate.getRate())
                        .divide(BigDecimal.valueOf(100))
                        .setScale(2, rounding(sheetId, claim)))
                .orElse(null);
    }

    /**
     * The floor applied last: (unless a correction, which has no floor) the greater of the floor in
     * force on the claim's date and the figure plus its late charge.
     */
    private BigDecimal floored(String sheetId, Claim claim, BigDecimal withCharge) {
        return claim.isCorrection() ? withCharge : withCharge.max(settings.floorOn(sheetId, claim.getDate()));
    }

    /**
     * The claim's figure: a settled claim's fixed due; else the rate figure its person's last
     * statement bound it to (unless PENDING: then live); else its live rate figure. Null is n/a.
     */
    public BigDecimal figure(String sheetId, Person person, Claim claim) {
        if (claim.getStatus() == ClaimStatus.SETTLED && claim.getSettledDue() != null) {
            return claim.getSettledDue();
        }
        if (claim.boundNow()) {
            return claim.getStatedDue();
        }
        return live(sheetId, person, claim);
    }

    /**
     * The claim's late charge on the sheet's {@code today}: for an OPEN or PENDING claim overdue (its due-by,
     * fixed when it was created, before today), for every full 30 days it is overdue the late percent in
     * force on that boundary date (the due-by plus 30, 60, 90 ... days) of {@code base}, each rounded to
     * two decimals as {@link #rounding} says, added up (a boundary at 0.00 adds nothing); 0.00 otherwise.
     * Never bound by a statement: it follows the sheet's today until the claim is settled.
     */
    public BigDecimal charge(String sheetId, Claim claim, BigDecimal base, LocalDate today) {
        return claim.getStatus().isOpen() ? chargeAsOpen(sheetId, claim, base, today) : BigDecimal.ZERO.setScale(2);
    }

    /** The late {@link #charge} the claim would have on {@code today} were it OPEN. */
    private BigDecimal chargeAsOpen(String sheetId, Claim claim, BigDecimal base, LocalDate today) {
        BigDecimal zero = BigDecimal.ZERO.setScale(2);
        // a correction (a negative amount) has no late charge
        if (base == null || today == null || claim.isCorrection()) {
            return zero;
        }
        // one charge per full 30 days overdue: the late percent in force on each boundary date
        // (the due-by plus 30, 60, 90 ... days) of the figure, rounded like the claim, added up
        LocalDate dueBy = claim.getDueBy();
        if (dueBy == null || !dueBy.isBefore(today)) {
            return zero;
        }
        long periods = ChronoUnit.DAYS.between(dueBy, today) / 30;
        RoundingMode rounding = rounding(sheetId, claim);
        BigDecimal sum = zero;
        for (long k = 1; k <= periods; k++) {
            BigDecimal latePct = settings.latePctOn(sheetId, dueBy.plusDays(30 * k));
            if (latePct.signum() == 0) {
                continue;
            }
            sum = sum.add(base.multiply(latePct).divide(BigDecimal.valueOf(100)).setScale(2, rounding));
        }
        return sum;
    }

    /**
     * The due the claim shows on the sheet's {@code today}: a settled claim's fixed due (it already
     * holds its charge and floor); else the greater of the floor in force on its date and its
     * {@link #figure} plus its late {@link #charge} (worked out on the figure). Null is n/a.
     */
    public BigDecimal shown(String sheetId, Person person, Claim claim, LocalDate today) {
        if (claim.getStatus() == ClaimStatus.SETTLED && claim.getSettledDue() != null) {
            return claim.getSettledDue();
        }
        BigDecimal figure = figure(sheetId, person, claim);
        return figure == null ? null : floored(sheetId, claim, figure.add(charge(sheetId, claim, figure, today)));
    }

    /**
     * The due the claim would show on {@code today} as an OPEN claim bound by no statement: the
     * greater of the floor and its {@link #live} figure (today's rates and grades) plus the late
     * charge as of today. Null is n/a.
     */
    public BigDecimal asOpenUnbound(String sheetId, Person person, Claim claim, LocalDate today) {
        BigDecimal live = live(sheetId, person, claim);
        return live == null ? null : floored(sheetId, claim, live.add(chargeAsOpen(sheetId, claim, live, today)));
    }

    /** Whether the claim keeps a figure of its own, whatever the rates do. */
    private static boolean keepsFigure(Claim claim) {
        return (claim.getStatus() == ClaimStatus.SETTLED && claim.getSettledDue() != null)
                || (claim.boundNow() && claim.getStatedDue() != null);
    }

    /**
     * The person's due-total: the sum of the dues shown (figures and late charges) of their claims that count (n/a ones add
     * nothing), 0.00 with none. Null (n/a) when their grade in force on the sheet's today has no rate
     * then — unless a claim that counts keeps a figure of its own, or has a due at another grade
     * (the one the person had on its date), or is dated on or before today and has a due (at a rate
     * that has since ended). At most the sheet's cap when one is set (n/a is not capped).
     */
    public BigDecimal total(String sheetId, Person person, List<Claim> theirs, LocalDate today) {
        List<Claim> counting = theirs.stream().filter(Claim::counts).toList();
        String gradeToday = person.gradeOn(today);
        boolean rateToday = rates.findInForce(sheetId, gradeToday, today).isPresent();
        if (!rateToday && counting.stream().noneMatch(claim -> keepsFigure(claim)
                || (!gradeToday.equals(person.gradeOn(claim.getDate())) && live(sheetId, person, claim) != null)
                || (!claim.getDate().isAfter(today) && live(sheetId, person, claim) != null))) {
            return null;
        }
        BigDecimal sum = BigDecimal.ZERO.setScale(2);
        for (Claim claim : counting) {
            BigDecimal figure = shown(sheetId, person, claim, today);
            if (figure != null) {
                sum = sum.add(figure);
            }
        }
        // the cap in force on the sheet's today
        BigDecimal cap = settings.capOn(sheetId, today);
        return cap != null && sum.compareTo(cap) > 0 ? cap.setScale(2) : sum;
    }
}
