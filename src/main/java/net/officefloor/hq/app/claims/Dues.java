package net.officefloor.hq.app.claims;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import net.officefloor.hq.app.people.Person;
import net.officefloor.hq.app.people.PersonRepository;
import net.officefloor.hq.app.rates.RateChange;
import net.officefloor.hq.app.rates.RateChangeRepository;
import net.officefloor.hq.app.rates.RateLookup;
import net.officefloor.hq.app.sheet.SheetSetting;
import java.util.Map;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetRepository;
import net.officefloor.hq.app.sheet.SheetSettings;
import net.officefloor.hq.app.pools.PoolService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/** The figures claims and people show: each claim's due and a person's due-total. */
@Component
public class Dues {

    private final RateLookup rates;
    private final RateChangeRepository rateChanges;
    private final SheetRepository sheets;
    private final ClaimRepository claims;
    private final SheetSettings settings;
    /** The pools, for each person's cut total (looked up lazily: the pools depend on the sheet, which depends on these). */
    private final ObjectProvider<PoolService> pools;
    private final PersonRepository people;

    public Dues(RateLookup rates, RateChangeRepository rateChanges, SheetRepository sheets, ClaimRepository claims,
            SheetSettings settings, ObjectProvider<PoolService> pools, PersonRepository people) {
        this.people = people;
        this.pools = pools;
        this.rateChanges = rateChanges;
        this.settings = settings;
        this.rates = rates;
        this.sheets = sheets;
        this.claims = claims;
    }

    /**
     * How the claim's live figures round: by the rounding mode in force on its date when one is; else half up when the claim is dated before the sheet's policy
     * date (its today when blank), half to even on or after it. A correction rounds by the date of
     * the claim it corrects.
     */
    public RoundingMode rounding(String sheetId, Claim claim) {
        LocalDate date = claim.getDate();
        if (claim.getCorrects() != null) {
            date = claims.findBySheetIdAndPersonIdAndNumber(sheetId, claim.getPersonId(), claim.getCorrects())
                    .stream().findFirst().map(Claim::getDate).orElse(date);
        }
        // a rounding mode in force on the date wins over the policy date
        RoundingMode mode = settings.roundingOn(sheetId, date);
        if (mode != null) {
            return mode;
        }
        LocalDate policy = sheets.findById(sheetId).map(Sheet::policyDateInForce).orElse(null);
        if (policy == null) {
            return RoundingMode.HALF_EVEN;
        }
        return date.isBefore(policy) ? RoundingMode.HALF_UP : RoundingMode.HALF_EVEN;
    }


    /**
     * The claim's rate figure: its amount at the rate of its person's grade in force on the claim's
     * date (a percent), rounded to two decimals as {@link #rounding} says; null (n/a) when no rate
     * applies then. No floor: the floor is applied to it before the late charge, in {@link #floored}.
     */
    public BigDecimal live(String sheetId, Person person, Claim claim) {
        return rates.inForce(sheetId, person.gradeOn(claim.getDate()), claim.getDate(), claim.getId())
                .map(rate -> claim.getAmount().multiply(rate)
                        .divide(BigDecimal.valueOf(100))
                        .setScale(2, rounding(sheetId, claim)))
                .orElse(null);
    }

    /**
     * The floor applied before the late charge: (unless a correction, which has no floor) the greater
     * of the floor in force on the claim's date and its rate figure. The late charge is worked out on
     * this floored figure.
     */
    private BigDecimal floored(String sheetId, Claim claim, BigDecimal figure) {
        return claim.isCorrection() ? figure : figure.max(settings.floorOn(sheetId, claim.getDate()));
    }

    /**
     * The claim's figure: a settled claim's fixed due; else the figure (late charge included) its person's last
     * statement bound it to (PENDING like any other); else its live rate figure. Null is n/a.
     */
    public BigDecimal figure(String sheetId, Person person, Claim claim) {
        if (claim.keepsSettledDue()) {
            return claim.getSettledDue();
        }
        if (claim.boundNow()) {
            return claim.getStatedDue();
        }
        return live(sheetId, person, claim);
    }

    /**
     * The claim's late charge on the sheet's {@code today}: for an OPEN or PENDING claim overdue (its due-by,
     * fixed when it was created, plus its grade's grace, before today: {@link #overdueFrom}), for every full
     * 30 days it is overdue the late percent in force on that boundary date (the due-by plus the grace plus
     * 30, 60, 90 ... days) of {@code base} plus the charges of the boundaries before it (compounding), each rounded to
     * two decimals as {@link #rounding} says, added up (a boundary at 0.00 adds nothing); 0.00 otherwise.
     * It follows the sheet's today until a statement binds it into the claim's figure or the claim is settled. A claim whose
     * late charge a steward waived has none.
     */
    public BigDecimal charge(String sheetId, Person person, Claim claim, BigDecimal base, LocalDate today) {
        return claim.getStatus().isOpen() ? chargeAsOpen(sheetId, person, claim, base, today) : BigDecimal.ZERO.setScale(2);
    }

    /**
     * The date the claim's overdue counts from: its due-by plus the grace days its person's grade
     * in force on the claim's date has in force on that date (the due-by itself with none). The claim
     * is overdue once this is before the sheet's today, and its late charge's 30-day boundaries count
     * from it.
     */
    public LocalDate overdueFrom(String sheetId, Person person, Claim claim) {
        LocalDate dueBy = claim.getDueBy();
        if (dueBy == null) {
            return null;
        }
        String grade = person == null ? null : person.gradeOn(claim.getDate());
        Integer grace = settings.gradeGraceOn(sheetId, grade, claim.getDate());
        return grace == null ? dueBy : dueBy.plusDays(grace);
    }

    /** Whether the claim is overdue on {@code today}: OPEN or PENDING and its {@link #overdueFrom} before today. */
    public boolean isOverdue(String sheetId, Person person, Claim claim, LocalDate today) {
        LocalDate from = overdueFrom(sheetId, person, claim);
        return claim.getStatus().isOpen() && from != null && today != null && from.isBefore(today);
    }

    /** The late {@link #charge} the claim would have on {@code today} were it OPEN. */
    private BigDecimal chargeAsOpen(String sheetId, Person person, Claim claim, BigDecimal base, LocalDate today) {
        BigDecimal zero = BigDecimal.ZERO.setScale(2);
        // a correction (a negative amount) has no late charge, nor has a claim whose charge was waived
        if (base == null || today == null || claim.isCorrection() || claim.isWaived()) {
            return zero;
        }
        // one charge per full 30 days overdue: the late percent in force on each boundary date
        // (the due-by plus the grace, plus 30, 60, 90 ... days) of the figure plus the earlier charges, rounded like the claim, added up
        LocalDate dueBy = overdueFrom(sheetId, person, claim);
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
            // compounding: each boundary's charge is on the figure plus the charges before it
            sum = sum.add(base.add(sum).multiply(latePct).divide(BigDecimal.valueOf(100)).setScale(2, rounding));
        }
        return sum;
    }

    /**
     * The due the claim shows on the sheet's {@code today}: a settled claim's fixed due (it already
     * holds its charge and floor); else the figure a statement bound it to (it already holds its floor
     * and charge); else its {@link #figure} floored (the greater of it and the floor in force on its
     * date) plus its late {@link #charge} worked out on that floored figure. Null is n/a.
     */
    public BigDecimal shown(String sheetId, Person person, Claim claim, LocalDate today) {
        if (claim.keepsSettledDue()) {
            return claim.getSettledDue();
        }
        BigDecimal figure = figure(sheetId, person, claim);
        if (figure == null) {
            return null;
        }
        // a figure a statement bound already holds its floor and late charge: it no longer follows today
        if (claim.boundNow()) {
            return floored(sheetId, claim, figure);
        }
        BigDecimal base = floored(sheetId, claim, figure);
        return base.add(charge(sheetId, person, claim, base, today));
    }

    /**
     * The figure a statement binds the claim to on {@code today}: its floored {@link #figure} plus its
     * late {@link #charge} worked out on that floored figure (a figure already bound stays as it is).
     * Null is n/a.
     */
    public BigDecimal bindable(String sheetId, Person person, Claim claim, LocalDate today) {
        BigDecimal figure = figure(sheetId, person, claim);
        if (figure == null || claim.keepsSettledDue() || claim.boundNow()) {
            return figure;
        }
        BigDecimal base = floored(sheetId, claim, figure);
        return base.add(charge(sheetId, person, claim, base, today));
    }

    /**
     * The due the claim would show on {@code today} as an OPEN claim bound by no statement: the
     * greater of the floor and its {@link #live} figure (today's rates and grades) plus the late
     * charge as of today worked out on that floored figure. Null is n/a.
     */
    public BigDecimal asOpenUnbound(String sheetId, Person person, Claim claim, LocalDate today) {
        BigDecimal live = live(sheetId, person, claim);
        if (live == null) {
            return null;
        }
        BigDecimal base = floored(sheetId, claim, live);
        return base.add(chargeAsOpen(sheetId, person, claim, base, today));
    }

    /** Whether the claim keeps a figure of its own, whatever the rates do. */
    private static boolean keepsFigure(Claim claim) {
        return (claim.keepsSettledDue())
                || (claim.boundNow() && claim.getStatedDue() != null);
    }

    /**
     * The person's due-total: the sum of the dues shown (figures and late charges) of their claims that count (n/a ones add
     * nothing), 0.00 with none. Null (n/a) when their grade in force on the sheet's today has no rate
     * then — unless a claim that counts keeps a figure of its own, or has a due at another grade
     * (the one the person had on its date), or is dated on or before today and has a due (at a rate
     * that has since ended). When the sheet has a cap, at most the cap less the person's cut total (not
     * below 0.00; n/a is not capped).
     */
    public BigDecimal total(String sheetId, Person person, List<Claim> theirs, LocalDate today) {
        return total(sheetId, person, theirs, List.of(), today);
    }

    /**
     * The person's {@link #total}, their own claims counting only the part no holder has (see
     * {@link #ownPart}), plus {@code held}: the parts they hold of other people's claims (a held
     * part makes the total a figure, not n/a).
     */
    public BigDecimal total(String sheetId, Person person, List<Claim> theirs, List<BigDecimal> held, LocalDate today) {
        List<Claim> counting = theirs.stream().filter(Claim::counts).toList();
        String gradeToday = person.gradeOn(today);
        boolean rateToday = rates.inForce(sheetId, gradeToday, today).isPresent();
        if (!rateToday && held.isEmpty() && counting.stream().noneMatch(claim -> keepsFigure(claim)
                || (!gradeToday.equals(person.gradeOn(claim.getDate())) && live(sheetId, person, claim) != null)
                || (!claim.getDate().isAfter(today) && live(sheetId, person, claim) != null))) {
            return null;
        }
        BigDecimal sum = BigDecimal.ZERO.setScale(2);
        for (Claim claim : counting) {
            BigDecimal figure = shown(sheetId, person, claim, today);
            if (figure != null) {
                sum = sum.add(ownPart(sheetId, claim, figure));
            }
        }
        for (BigDecimal part : held) {
            sum = sum.add(part);
        }
        // the cap in force on the date of their latest claim that counts (none: the sheet's today),
        // less the person's cut total
        return capped(sum, settings.capOn(sheetId, capDate(counting, today)), sheetId, person);
    }

    /** The date whose cap holds a person's total: that of their latest claim that counts; {@code otherwise} with none. */
    private static LocalDate capDate(List<Claim> counting, LocalDate otherwise) {
        return counting.stream().map(Claim::getDate).filter(java.util.Objects::nonNull)
                .max(java.util.Comparator.naturalOrder()).orElse(otherwise);
    }

    /**
     * The sum held to the cap less the person's cut total (not below 0.00); the sum as it is when
     * there is no cap.
     */
    private BigDecimal capped(BigDecimal sum, BigDecimal cap, String sheetId, Person person) {
        if (cap == null) {
            return sum;
        }
        BigDecimal cut = cutTotal(sheetId, person);
        BigDecimal room = cap.subtract(cut).max(BigDecimal.ZERO).setScale(2);
        return sum.compareTo(room) > 0 ? room : sum;
    }

    /** The person's cut total: their cuts across every pool they are a member of, 0.00 with none. */
    public BigDecimal cutTotal(String sheetId, Person person) {
        return pools.getObject().cutTotals(sheetId).getOrDefault(person.getId(), BigDecimal.ZERO).setScale(2);
    }

    /** A holder's part of a claim's due: the due times their share divided by 100, rounded half to even. */
    public static BigDecimal part(BigDecimal due, BigDecimal share) {
        return due.multiply(share).divide(BigDecimal.valueOf(100)).setScale(2, RoundingMode.HALF_EVEN);
    }

    /**
     * A holder's part of the claim: for a settled claim (its parts frozen), its kept due times their
     * share divided by 100 ({@link #part(BigDecimal, BigDecimal)}); else the claim's amount times their
     * share divided by 100, times the rate of the holder's own grade in force on the claim's date
     * divided by 100, rounded like the claim. Null when the holder's grade has no rate then (the part
     * counts as 0.00), or, for a settled claim, when its due is n/a.
     */
    public BigDecimal part(String sheetId, Claim claim, Claim.Share share, BigDecimal due) {
        if (claim.keepsSettledDue()) {
            return due == null ? null : part(due, share.share());
        }
        Person holder = people.findById(share.personId()).orElse(null);
        if (holder == null) {
            return null;
        }
        return rates.inForce(sheetId, holder.gradeOn(claim.getDate()), claim.getDate(), claim.getId())
                .map(rate -> claim.getAmount().multiply(share.share()).divide(BigDecimal.valueOf(100))
                        .multiply(rate).divide(BigDecimal.valueOf(100))
                        .setScale(2, rounding(sheetId, claim)))
                .orElse(null);
    }

    /** The part of a claim's due its own person keeps: the due less every holder's {@link #part} (n/a ones 0.00). */
    public BigDecimal ownPart(String sheetId, Claim claim, BigDecimal due) {
        BigDecimal own = due;
        for (Claim.Share share : claim.getShares()) {
            BigDecimal part = part(sheetId, claim, share, due);
            if (part != null) {
                own = own.subtract(part);
            }
        }
        return own;
    }

    // ---- figures as they stood at the end of a past day ----

    /**
     * The sheet as it stood at the end of {@code day}: the rate sets and setting records made while
     * its today was on or before the day. The day stands in for the sheet's today.
     */
    public record Past(LocalDate day, List<RateChange> rates, List<SheetSetting> settings,
            List<List<RateChange>> ancestorRates) {
    }

    /** The sheet as it stood at the end of {@code day}. */
    public Past past(String sheetId, LocalDate day) {
        return new Past(day, rateChanges.findBySheetIdOrderByIdAsc(sheetId), settings.recordedBy(sheetId, day),
                rates.ancestorChanges(sheetId));
    }

    /** The claim's {@link #live} rate figure as the rates and grades stood at the end of the past day. */
    public BigDecimal liveAsOf(String sheetId, Person person, Claim claim, Past past) {
        String grade = person.gradeOn(claim.getDate(), past.day());
        return RateLookup.inForce(past.rates(), past.ancestorRates(), past.day(), grade, claim.getDate(), claim.getId())
                .map(rate -> claim.getAmount().multiply(rate)
                        .divide(BigDecimal.valueOf(100))
                        .setScale(2, rounding(sheetId, claim)))
                .orElse(null);
    }

    /** Whether the claim, with {@code statusThen} its status at the end of the past day, kept a settled due then. */
    private static boolean keptSettledDue(Claim claim, ClaimStatus statusThen) {
        return statusThen == ClaimStatus.SETTLED && claim.getSettledDue() != null;
    }

    /** Whether the claim's binding held at the end of the past day: bound then (PENDING like any other). */
    private static boolean boundThen(Claim claim, ClaimStatus statusThen, LocalDate day) {
        return claim.statedAsOf(day);
    }

    /** The claim's {@link #figure} at the end of the past day, {@code statusThen} its status then. */
    public BigDecimal figureAsOf(String sheetId, Person person, Claim claim, ClaimStatus statusThen, Past past) {
        if (keptSettledDue(claim, statusThen)) {
            return claim.getSettledDue();
        }
        if (boundThen(claim, statusThen, past.day())) {
            return claim.getStatedDue();
        }
        return liveAsOf(sheetId, person, claim, past);
    }

    /** The due the claim showed at the end of the past day ({@link #shown} with the day as today). */
    public BigDecimal shownAsOf(String sheetId, Person person, Claim claim, ClaimStatus statusThen, Past past) {
        if (keptSettledDue(claim, statusThen)) {
            return claim.getSettledDue();
        }
        BigDecimal figure = figureAsOf(sheetId, person, claim, statusThen, past);
        if (figure == null) {
            return null;
        }
        BigDecimal base = flooredAsOf(claim, figure, past);
        return base.add(statusThen != null && statusThen.isOpen()
                && !boundThen(claim, statusThen, past.day())
                ? chargeAsOf(sheetId, person, claim, base, past) : BigDecimal.ZERO.setScale(2));
    }

    /** The figure {@link #floored} by the floor as set at the end of the past day. */
    private static BigDecimal flooredAsOf(Claim claim, BigDecimal figure, Past past) {
        return claim.isCorrection() ? figure : figure.max(SheetSettings.floorOn(past.settings(), claim.getDate()));
    }

    /**
     * The figure a statement as of the past day binds the claim to: its floored {@link #figureAsOf}
     * plus the late charge it had then on that floored figure (a figure bound then stays as it was).
     * Null is n/a.
     */
    public BigDecimal bindableAsOf(String sheetId, Person person, Claim claim, ClaimStatus statusThen, Past past) {
        BigDecimal figure = figureAsOf(sheetId, person, claim, statusThen, past);
        if (figure == null || keptSettledDue(claim, statusThen) || boundThen(claim, statusThen, past.day())
                || statusThen == null || !statusThen.isOpen()) {
            return figure;
        }
        BigDecimal base = flooredAsOf(claim, figure, past);
        return base.add(chargeAsOf(sheetId, person, claim, base, past));
    }

    /** The late charge an OPEN claim had at the end of the past day, by the late percents set by then. */
    private BigDecimal chargeAsOf(String sheetId, Person person, Claim claim, BigDecimal base, Past past) {
        BigDecimal zero = BigDecimal.ZERO.setScale(2);
        LocalDate today = past.day();
        // counted from the due-by plus the grace of the claim's grade as both stood then
        LocalDate dueBy = claim.getDueBy();
        if (dueBy != null) {
            String grade = person == null ? null : person.gradeOn(claim.getDate(), today);
            dueBy = dueBy.plusDays(SheetSettings.gradeGraceOn(past.settings(), grade, claim.getDate()));
        }
        if (base == null || claim.isCorrection() || claim.waivedBy(today) || dueBy == null || !dueBy.isBefore(today)) {
            return zero;
        }
        long periods = ChronoUnit.DAYS.between(dueBy, today) / 30;
        RoundingMode rounding = rounding(sheetId, claim);
        BigDecimal sum = zero;
        for (long k = 1; k <= periods; k++) {
            BigDecimal latePct = SheetSettings.latePctOn(past.settings(), dueBy.plusDays(30 * k));
            if (latePct.signum() == 0) {
                continue;
            }
            // compounding: each boundary's charge is on the figure plus the charges before it
            sum = sum.add(base.add(sum).multiply(latePct).divide(BigDecimal.valueOf(100)).setScale(2, rounding));
        }
        return sum;
    }

    /**
     * The person's {@link #total} at the end of the past day: {@code counting} their claims that
     * counted then, {@code statusThen} each one's status then (by id); the day stands in for the
     * sheet's today (the grade and rate in force, the floor, late charges and the cap).
     */
    public BigDecimal totalAsOf(String sheetId, Person person, List<Claim> counting, Map<Long, ClaimStatus> statusThen,
            Past past) {
        LocalDate day = past.day();
        String gradeThen = person.gradeOn(day, day);
        boolean rateThen = RateLookup.inForce(past.rates(), past.ancestorRates(), day, gradeThen, day).isPresent();
        if (!rateThen && counting.stream().noneMatch(claim -> {
            ClaimStatus status = statusThen.get(claim.getId());
            BigDecimal live = liveAsOf(sheetId, person, claim, past);
            return keptSettledDue(claim, status)
                    || (boundThen(claim, status, day) && claim.getStatedDue() != null)
                    || (!gradeThen.equals(person.gradeOn(claim.getDate(), day)) && live != null)
                    || (!claim.getDate().isAfter(day) && live != null);
        })) {
            return null;
        }
        BigDecimal sum = BigDecimal.ZERO.setScale(2);
        for (Claim claim : counting) {
            BigDecimal shown = shownAsOf(sheetId, person, claim, statusThen.get(claim.getId()), past);
            if (shown != null) {
                sum = sum.add(shown);
            }
        }
        return capped(sum, SheetSettings.capOn(past.settings(), capDate(counting, day)), sheetId, person);
    }
}
