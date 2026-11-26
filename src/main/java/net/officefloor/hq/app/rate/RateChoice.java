package net.officefloor.hq.app.rate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * The rate a claim is worked out at, minding forward-only rates: of a grade's rates whose from-date is on
 * or before the claim's date, the latest-dated one with a version that applies to the claim (its newest
 * such version), a forward-only version applying only to claims added after it was saved. Empty when
 * none applies, or when that version's to-date is before the date.
 */
public final class RateChoice {

    /** One version of a rate: its percent, to-date and forward-only stamp (null: applies to every claim). */
    public record Values(BigDecimal pct, LocalDate to, Long forwardAfter) {

        boolean appliesTo(long addedSeq) {
            return forwardAfter == null || addedSeq > forwardAfter;
        }
    }

    /** A rate of the grade: its from-date, its newest values and (looked up only when needed) its older ones, newest first. */
    public record Candidate(LocalDate from, Values newest, Supplier<List<Values>> older) {
    }

    private RateChoice() {
    }

    public static Optional<Rate> choose(String sheetId, String grade, LocalDate date, long addedSeq,
            List<Candidate> candidates) {
        List<Candidate> dated = candidates.stream()
                .filter(c -> c.from() == null || !c.from().isAfter(date))
                .sorted(Comparator.comparing(Candidate::from, Comparator.nullsFirst(Comparator.<LocalDate>naturalOrder()))
                        .reversed())
                .toList();
        for (Candidate c : dated) {
            Optional<Values> applies = c.newest().appliesTo(addedSeq) ? Optional.of(c.newest())
                    : c.older().get().stream().filter(v -> v.appliesTo(addedSeq)).findFirst();
            if (applies.isPresent()) {
                Values v = applies.get();
                if (v.to() != null && v.to().isBefore(date)) {
                    return Optional.empty();
                }
                Rate rate = new Rate(sheetId, grade, c.from(), v.pct());
                rate.setToDate(v.to());
                return Optional.of(rate);
            }
        }
        return Optional.empty();
    }

    /** The live rate as a candidate, its older versions read from the store when needed. */
    public static Candidate of(Rate r, RateVersionRepository versions) {
        return new Candidate(r.getFromDate(), new Values(r.getPct(), r.getToDate(), r.getForwardAfter()),
                () -> versions.findByRateIdOrderByVersionDesc(r.getId()).stream()
                        .map(v -> new Values(v.getPct(), v.getToDate(), v.getForwardAfter())).toList());
    }
}
