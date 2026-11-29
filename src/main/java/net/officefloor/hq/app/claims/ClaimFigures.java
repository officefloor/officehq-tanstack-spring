package net.officefloor.hq.app.claims;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import net.officefloor.hq.app.people.Person;
import net.officefloor.hq.app.rates.RateChain;
import net.officefloor.hq.app.settings.DatedSettings;
import net.officefloor.hq.app.settings.Setting;
import net.officefloor.hq.app.settings.SettingRepository;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetRepository;
import org.springframework.stereotype.Component;

/** The figure a claim shows and totals, worked out from the claim, its person and the sheet's rates. */
@Component
public class ClaimFigures {

    private final RateChain rates;
    private final SettingRepository settings;
    private final DatedSettings dated;
    private final SheetRepository sheets;
    private final ClaimRepository claims;

    public ClaimFigures(RateChain rates, SettingRepository settings, DatedSettings dated, SheetRepository sheets,
                        ClaimRepository claims) {
        this.rates = rates;
        this.dated = dated;
        this.settings = settings;
        this.sheets = sheets;
        this.claims = claims;
    }

    /** What a claim's figure is worked out from: the sheet's today, its settings, its rates and its numbered claims —
     *  as they are now ({@link #live}), or as they stood at the end of a past day (a statement as of a date). */
    public interface Book {
        /** The date that stands in for the sheet's today. */
        LocalDate today();
        /** The sheet's policy date (blank: {@link #today}). */
        LocalDate policyDate();
        /** The date of the sheet's claim with this number, if any. */
        java.util.Optional<LocalDate> dateOfClaimNumbered(String number);
        /** A dated setting's value in force on a date; empty when blank or nothing is recorded on or before it. */
        java.util.Optional<String> dated(String key, LocalDate on);
        /** A grade's rate in force on a date. */
        default java.util.Optional<net.officefloor.hq.app.rates.Rate> rateInForce(net.officefloor.hq.app.people.Grade grade, LocalDate on) {
            return rateInForce(grade, on, Long.MAX_VALUE);
        }
        /** A grade's rate in force on a date for a claim added at {@code addedSeq}: a forward-only rate saved after
         *  the claim was added is passed over. */
        java.util.Optional<net.officefloor.hq.app.rates.Rate> rateInForce(net.officefloor.hq.app.people.Grade grade, LocalDate on, long addedSeq);
    }

    /** The sheet as it is now. */
    public Book live(String sheetId) {
        return new Book() {
            public LocalDate today() { return sheets.findById(sheetId).map(Sheet::getToday).orElseGet(LocalDate::now); }
            public LocalDate policyDate() { return ClaimFigures.this.policyDate(sheetId); }
            public java.util.Optional<LocalDate> dateOfClaimNumbered(String number) {
                return claims.findFirstBySheetIdAndNumber(sheetId, number).map(Claim::getDate);
            }
            public java.util.Optional<String> dated(String key, LocalDate on) { return dated.on(sheetId, key, on); }
            public java.util.Optional<net.officefloor.hq.app.rates.Rate> rateInForce(net.officefloor.hq.app.people.Grade grade, LocalDate on, long addedSeq) {
                return rates.inForce(sheetId, grade, on, addedSeq);
            }
        };
    }

    /** The sheet's policy date: the date set, or (blank) the sheet's today. */
    public LocalDate policyDate(String sheetId) {
        String v = settings.findById(new Setting.Key(sheetId, Setting.POLICY_DATE)).map(Setting::getValue).orElse(null);
        if (v != null && !v.isBlank()) return LocalDate.parse(v);
        return sheets.findById(sheetId).map(Sheet::getToday).orElseGet(LocalDate::now);
    }

    /** The date that decides how a claim rounds: its own date, or for a correction the date of the claim it corrects. */
    public LocalDate roundDate(Claim claim) {
        return roundDate(live(claim.getSheetId()), claim);
    }

    static LocalDate roundDate(Book book, Claim claim) {
        if (claim.getCorrects() == null) return claim.getDate();
        return book.dateOfClaimNumbered(claim.getCorrects()).orElse(claim.getDate());
    }

    /** How the claim's live figures round: by the rounding mode in force on its {@link #roundDate rounding date} when
     *  one is; otherwise half up when that date is before the sheet's policy date, else half to even. */
    public RoundingMode rounding(String sheetId, Claim claim) {
        return rounding(live(sheetId), claim);
    }

    static RoundingMode rounding(Book book, Claim claim) {
        LocalDate on = roundDate(book, claim);
        java.util.Optional<String> mode = book.dated(Setting.ROUNDING, on);
        if (mode.isPresent() && Setting.HALF_UP.equals(mode.get())) return RoundingMode.HALF_UP;
        if (mode.isPresent() && Setting.HALF_EVEN.equals(mode.get())) return RoundingMode.HALF_EVEN;
        return on.isBefore(book.policyDate()) ? RoundingMode.HALF_UP : RoundingMode.HALF_EVEN;
    }

    /** The sheet's late percent in force on a date (a claim's date): charged on an overdue claim's figure for every full
     *  30 days overdue (0.00 before any is recorded). */
    public BigDecimal latePct(String sheetId, LocalDate on) {
        return latePct(live(sheetId), on);
    }

    static BigDecimal latePct(Book book, LocalDate on) {
        return new BigDecimal(book.dated(Setting.LATE_PCT, on).orElse(Setting.DEFAULT_LATE_PCT));
    }

    /** The sheet's terms in days in force on a date: a claim of that date is due by it plus these (14 before any is recorded). */
    public int terms(String sheetId, LocalDate on) {
        return Integer.parseInt(dated.on(sheetId, Setting.TERMS, on).orElse(Setting.DEFAULT_TERMS));
    }

    /** The terms in days of a grade in force on a date: its own terms when they are set then, otherwise the sheet's terms then. */
    public int terms(String sheetId, net.officefloor.hq.app.people.Grade grade, LocalDate on) {
        if (grade != null) {
            var v = dated.on(sheetId, Setting.termsOf(grade), on);
            if (v.isPresent()) return Integer.parseInt(v.get());
        }
        return terms(sheetId, on);
    }

    /** The terms in days of a claim of the person dated {@code on}: the person's own terms in force then, else their grade's terms in
     *  force then, else the sheet's terms then. */
    public int terms(String sheetId, net.officefloor.hq.app.people.Person person, LocalDate on) {
        Integer own = person.termsOn(on);
        if (own != null) return own;
        return terms(sheetId, person.gradeOn(on), on);
    }

    /** The sheet's floor in force on a date (a claim's date): the least live due a claim has (1.00 before any is recorded). */
    public BigDecimal floor(String sheetId, LocalDate on) {
        return floor(live(sheetId), on);
    }

    static BigDecimal floor(Book book, LocalDate on) {
        return new BigDecimal(book.dated(Setting.FLOOR, on).orElse(Setting.DEFAULT_FLOOR));
    }

    /** Whether the claim counts in the live totals (claimed, due-totals, the sheet's totals, a period's total): an OPEN or
     *  PENDING or SETTLED claim, except an OPEN or PENDING one of a person whose retirement date is reached on
     *  {@code today} (a hold, the claim's own or its person's, takes nothing out: it only bears on the pools); a claim bound by a
     *  statement counts whatever its date. A claim deferred on {@code today} counts in none. */
    public static boolean countsLive(Person person, Claim claim, LocalDate today) {
        if (!claim.getStatus().counts()) return false;
        if (claim.deferredOn(today)) return false;
        if (claim.isStated()) return true;
        return !(claim.getStatus().isOpen() && person.retiredOn(today));
    }

    /** Whether the claim counts in claimed (a person's claimed and the sheet's claimed-total): as {@link #countsLive}. */
    public static boolean countsClaimed(Person person, Claim claim, LocalDate today) {
        if (!claim.getStatus().counts()) return false;
        if (claim.deferredOn(today)) return false;
        if (claim.isStated()) return true;
        return !(claim.getStatus().isOpen() && person.retiredOn(today));
    }

    /** The status a claim had at the end of {@code end}, as its status log (oldest first) records it: the last entry
     *  made on or before that day; empty when the claim was added after it. A claim with no log at all (added before
     *  the log was kept) is taken at its status now. */
    public static java.util.Optional<ClaimStatus> statusAt(Claim claim, java.util.List<ClaimLogEntry> log, LocalDate end) {
        if (log == null || log.isEmpty()) return java.util.Optional.of(claim.getStatus());
        ClaimStatus at = null;
        for (ClaimLogEntry e : log) {
            if (!e.getOnDate().isAfter(end)) at = e.getStatus();
        }
        return java.util.Optional.ofNullable(at);
    }

    /** Whether the claim counts in a period ending {@code end}: by the live rules ({@link #countsLive}), taken at the
     *  status it had at the end of that day ({@link #statusAt}); not at all when it was added after. */
    public static boolean countsAt(Person person, Claim claim, java.util.List<ClaimLogEntry> log, LocalDate end, LocalDate today) {
        ClaimStatus status = statusAt(claim, log, end).orElse(null);
        if (status == null || !status.counts()) return false;
        if (claim.deferredOn(today)) return false;
        if (claim.isStated()) return true;
        // a retirement reached sets aside only a claim that is still open (a hold sets aside nothing)
        return !(status.isOpen() && claim.getStatus().isOpen() && person.retiredOn(today));
    }

    /** The claim's due: the due fixed when it was settled (its late charge frozen in); else, while a statement binds
     *  it, the due as shown when it was bound (late charge included; null when that was n/a); otherwise the greater of
     *  the sheet's floor in force on its date and its {@link #boundFigureOf figure}, plus its {@link #lateCharge late
     *  charge} worked out on that floored figure (a correction: its figure alone, no floor and no charge). Null when the figure is n/a. */
    public BigDecimal figureOf(String sheetId, Person person, Claim claim) {
        return figureOf(live(sheetId), person, claim);
    }

    /** {@link #figureOf} worked out from {@code book}. */
    public static BigDecimal figureOf(Book book, Person person, Claim claim) {
        if (claim.getSettledDue() != null) return claim.getSettledDue();
        if (claim.isStated()) return claim.getStatedDue(); // bound as shown, late charge and all
        BigDecimal figure = boundFigureOf(book, person, claim);
        if (figure == null) return null;
        // the floor first, then the late charge worked out on the floored figure
        BigDecimal least = floored(book, claim, figure);
        return least.add(lateCharge(book, person, claim, least));
    }

    /** The figure under a claim's due: the due its person's latest statement bound it to (late charge included);
     *  otherwise its rate figure (no floor). Null when that figure is n/a. (A settled claim: its settled due.) */
    public BigDecimal boundFigureOf(String sheetId, Person person, Claim claim) {
        return boundFigureOf(live(sheetId), person, claim);
    }

    /** {@link #boundFigureOf} worked out from {@code book}. */
    public static BigDecimal boundFigureOf(Book book, Person person, Claim claim) {
        if (claim.getSettledDue() != null) return claim.getSettledDue();
        if (claim.isStated()) return claim.getStatedDue();
        return dueOn(book, person, claim);
    }

    /** The due the claim would have today as an OPEN claim bound by no statement: the greater of the floor in force on
     *  its date and its rate figure, plus the late charge it would carry today on that floored figure. Null when that figure is n/a. */
    public BigDecimal openFigureOf(String sheetId, Person person, Claim claim) {
        Book book = live(sheetId);
        BigDecimal figure = dueOn(book, person, claim);
        if (figure == null) return null;
        BigDecimal least = floored(book, claim, figure);
        return least.add(lateChargeOf(book, person, claim, least));
    }

    /** A due raised to the sheet's floor in force on the claim's date (a correction has no floor). */
    private static BigDecimal floored(Book book, Claim claim, BigDecimal due) {
        return claim.isCorrection() ? due : due.max(floor(book, claim.getDate()));
    }

    /** An OPEN (or PENDING) claim's late charge: for every full 30 days its due-by (fixed
     *  when it was created) is before the sheet's today, the late percent in force on that boundary date of {@code figure} plus the charges of the boundaries before it (compounding),
     *  rounded by the claim's {@link #rounding}, the charges added up; it follows the sheet's today (a claim a statement
     *  binds shows the due it was bound to instead). Zero when not overdue. */
    private static BigDecimal lateCharge(Book book, Person person, Claim claim, BigDecimal figure) {
        BigDecimal zero = BigDecimal.ZERO.setScale(2);
        if (!claim.getStatus().isOpen()) return zero;
        return lateChargeOf(book, person, claim, figure);
    }

    /** The late charge on {@code figure} as though the claim were open (none on a correction). */
    private static BigDecimal lateChargeOf(Book book, Person person, Claim claim, BigDecimal figure) {
        BigDecimal zero = BigDecimal.ZERO.setScale(2);
        if (claim.isCorrection()) return zero;
        if (claim.isWaived()) return zero; // a waived claim bears no late charge
        LocalDate today = book.today();
        if (claim.deferredOn(today)) return zero; // a deferred claim is not overdue
        LocalDate dueBy = graceBy(book, person, claim);
        long periods = ChronoUnit.DAYS.between(dueBy, today) / 30;
        if (periods <= 0) return zero;
        // one charge per full 30 days overdue: the late percent in force on that boundary (the due-by plus 30, 60, 90 ...
        // days) of the figure plus the charges of the boundaries before it, each rounded like the claim, the charges added up
        RoundingMode mode = rounding(book, claim);
        BigDecimal total = zero;
        for (long n = 1; n <= periods; n++) {
            BigDecimal pct = latePct(book, dueBy.plusDays(30 * n));
            if (pct.signum() == 0) continue;
            // compounding: charged on the figure plus the charges of the boundaries before it
            total = total.add(figure.add(total).multiply(pct).movePointLeft(2).setScale(2, mode));
        }
        return total;
    }

    /** The days of grace a claim has: the grace in force on its date of its person's grade in force on that date
     *  (0 when none). */
    static int graceDays(Book book, Person person, Claim claim) {
        if (person == null) return 0;
        var grade = person.gradeOn(claim.getDate());
        if (grade == null) return 0;
        return book.dated(Setting.graceOf(grade), claim.getDate()).map(Integer::parseInt).orElse(0);
    }

    /** The date from which a claim counts as late: its due-by plus its {@link #graceDays grace}. Null without a due-by. */
    static LocalDate graceBy(Book book, Person person, Claim claim) {
        LocalDate dueBy = claim.getDueBy();
        return dueBy == null ? null : dueBy.plusDays(graceDays(book, person, claim));
    }

    /** Whether a claim is overdue on the sheet's today: OPEN or PENDING, and its due-by plus its grace is before it. */
    public boolean isOverdue(String sheetId, Person person, Claim claim, LocalDate today) {
        if (!claim.getStatus().isOpen() || claim.getDueBy() == null) return false;
        return graceBy(live(sheetId), person, claim).isBefore(today);
    }

    /** The claim's rate figure: its amount at the person's grade's rate in force on the claim's date, rounded by its
     *  {@link #rounding} (no floor); null when no rate of the grade applies on that date. */
    private static BigDecimal dueOn(Book book, Person person, Claim claim) {
        BigDecimal amount = claim.getAmount();
        RoundingMode mode = rounding(book, claim);
        return book.rateInForce(person.gradeOn(claim.getDate()), claim.getDate(), claim.getAddedSeq())
                .map(r -> amount.multiply(r.getRate()).movePointLeft(2).setScale(2, mode))
                .orElse(null);
    }

    /** A holder's part of a shared claim: the claim's amount times their share divided by 100, times the rate of the
     *  holder's own grade in force on the claim's date divided by 100, rounded like the claim; empty when the holder's
     *  grade has no rate then (their part is then 0.00 to the claim's own person). A settled claim keeps its parts as
     *  frozen: its settled due times the share divided by 100. */
    static java.util.Optional<BigDecimal> holderPart(Book book, Claim claim, ClaimShare share, Person holder) {
        if (claim.getSettledDue() != null) return java.util.Optional.of(share.partOf(claim.getSettledDue()));
        if (holder == null) return java.util.Optional.empty();
        RoundingMode mode = rounding(book, claim);
        return book.rateInForce(holder.gradeOn(claim.getDate()), claim.getDate(), claim.getAddedSeq())
                .map(r -> claim.getAmount().multiply(share.getShare()).movePointLeft(2)
                        .multiply(r.getRate()).movePointLeft(2).setScale(2, mode));
    }

    /** The part {@code personId} has of a claim whose due is {@code due}: for its own person the due less the holders'
     *  {@link #holderPart parts} (0.00 for a holder whose grade has no rate); for a holder their part (null when their
     *  grade has no rate); else null. Null when the due is n/a. */
    public static BigDecimal partFor(Book book, java.util.function.Function<Long, Person> people, Claim claim,
                                     Long personId, BigDecimal due) {
        if (due == null) return null;
        BigDecimal zero = BigDecimal.ZERO.setScale(2);
        if (personId.equals(claim.getPersonId())) {
            BigDecimal parts = zero;
            for (ClaimShare s : claim.getShares()) {
                parts = parts.add(holderPart(book, claim, s, people.apply(s.getPersonId())).orElse(zero));
            }
            return due.subtract(parts);
        }
        for (ClaimShare s : claim.getShares()) {
            if (s.getPersonId().equals(personId)) {
                return holderPart(book, claim, s, people.apply(personId)).orElse(null);
            }
        }
        return null;
    }

    /** {@link #partFor(Book, java.util.function.Function, Claim, Long, BigDecimal)} on the sheet as it is now. */
    public BigDecimal partFor(String sheetId, java.util.function.Function<Long, Person> people, Claim claim,
                              Long personId, BigDecimal due) {
        return partFor(live(sheetId), people, claim, personId, due);
    }
}
