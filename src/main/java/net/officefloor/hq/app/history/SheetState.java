package net.officefloor.hq.app.history;

import java.math.BigDecimal;
import net.officefloor.hq.app.rate.Rate;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimStatus;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.sheet.Sheet;

/**
 * Everything a person's figures depend on, as it stood at one moment: the sheet's dated settings and
 * policy date, its rates, its people and their claims (statuses, settled and stated figures included).
 * It rebuilds them as plain objects (never stored) to work the figures out as they stood then.
 */
public record SheetState(LocalDate policyDate, List<SettingRec> settings, List<RateRec> rates,
                         List<PersonRec> people, List<ClaimRec> claims) {

    /** The state before anything was made on the sheet. */
    public static final SheetState EMPTY = new SheetState(null, List.of(), List.of(), List.of(), List.of());

    public record SettingRec(String key, LocalDate from, String value) {}

    /**
     * A rate as it stood: its version in force, with {@code forwardAfter} when that version is
     * forward-only (see {@code Rate#getForwardAfter}), and its older versions, newest first (none in a
     * state kept before rates were forward-only).
     */
    public record RateRec(String grade, LocalDate from, LocalDate to, BigDecimal pct, Long forwardAfter,
                          List<VersionRec> older) {}

    /** An older version of a rate as it stood. */
    public record VersionRec(LocalDate to, BigDecimal pct, Long forwardAfter) {}

    public record HoldRec(LocalDate from, LocalDate to) {}

    public record PersonRec(Long id, String name, String grade, Map<LocalDate, String> gradesFrom, Integer terms,
                            LocalDate retiredFrom, List<HoldRec> holds, Map<LocalDate, Integer> termsFrom) {

        /** The person as they stood, as a plain object. */
        public Person toPerson(String sheetId) {
            Person p = new Person(sheetId, name, grade);
            if (gradesFrom != null) gradesFrom.forEach(p::setGradeFrom);
            p.setTerms(terms);
            if (termsFrom != null) termsFrom.forEach(p::setTermsFrom);
            p.setRetiredFrom(retiredFrom);
            if (holds != null) holds.forEach(h -> p.addHold(h.from(), h.to()));
            return p;
        }
    }

    public record ClaimRec(Long id, Long personId, BigDecimal amount, LocalDate date, ClaimStatus status,
                           String number, BigDecimal settledDue, boolean stated, BigDecimal statedDue,
                           String corrects, LocalDate dueBy, LocalDate deferredUntil, Long addedSeq, boolean held,
                           boolean deferredBound) {

        /** The claim as it stood, as a plain object. */
        public Claim toClaim(String sheetId) {
            Claim c = new Claim(sheetId, personId, amount, date, "");
            c.setStatus(status);
            c.setNumber(number);
            c.setSettledDue(settledDue);
            if (stated) c.bind(statedDue);
            c.setCorrects(corrects);
            c.setDueBy(dueBy);
            c.setDeferredUntil(deferredUntil);
            c.setDeferredBound(deferredBound);
            c.setAddedSeq(addedSeq);
            c.setHeld(held);
            return c;
        }
    }

    /** The person as they stood; none when they were not on the sheet yet. */
    public Optional<PersonRec> person(Long id) {
        return people.stream().filter(p -> p.id().equals(id)).findFirst();
    }

    /** The sheet's settings as they stood, as a plain sheet whose today is {@code today}. */
    public Sheet toSheet(String sheetId, LocalDate today) {
        Sheet sheet = new Sheet(sheetId, "history");
        sheet.setToday(today);
        sheet.setPolicyDate(policyDate);
        settings.forEach(s -> sheet.record(s.key(), s.from(), s.value()));
        return sheet;
    }

    /**
     * The grade's rate percent in force on {@code date} as the rates stood: the one with the latest
     * from-date on or before it, else the one with none; none when that rate's to-date is before it.
     */
    public Optional<BigDecimal> rateInForce(String grade, LocalDate date) {
        return rates.stream()
                .filter(r -> r.grade().equals(grade))
                .filter(r -> r.from() == null || !r.from().isAfter(date))
                .max(Comparator.comparing(RateRec::from, Comparator.nullsFirst(Comparator.naturalOrder())))
                .filter(r -> r.to() == null || !date.isAfter(r.to()))
                .map(RateRec::pct);
    }

    /**
     * The grade's rate percent for a claim dated {@code date} and added under {@code addedSeq} as
     * the rates stood: as {@link #rateInForce}, but a forward-only version saved after the claim was
     * added is passed over for the version before it, and a rate with no version that applies to the
     * claim for the one with the next-latest from-date.
     */
    public Optional<BigDecimal> rateForClaim(String grade, LocalDate date, Long addedSeq) {
        List<RateRec> candidates = rates.stream()
                .filter(r -> r.grade().equals(grade))
                .filter(r -> r.from() == null || !r.from().isAfter(date))
                .sorted(Comparator.comparing(RateRec::from, Comparator.nullsFirst(Comparator.naturalOrder())).reversed())
                .toList();
        for (RateRec r : candidates) {
            if (Rate.appliesToClaim(r.forwardAfter(), addedSeq)) {
                return r.to() == null || !date.isAfter(r.to()) ? Optional.of(r.pct()) : Optional.empty();
            }
            for (VersionRec v : r.older() == null ? List.<VersionRec>of() : r.older()) {
                if (Rate.appliesToClaim(v.forwardAfter(), addedSeq)) {
                    return v.to() == null || !date.isAfter(v.to()) ? Optional.of(v.pct()) : Optional.empty();
                }
            }
        }
        return Optional.empty();
    }
}
