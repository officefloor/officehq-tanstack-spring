package net.officefloor.hq.app.rates;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RateChangeRepository extends JpaRepository<RateChange, Long> {

    /** The sheet's rate sets, oldest first. */
    List<RateChange> findBySheetIdOrderByIdAsc(String sheetId);

    /**
     * The grade's rate in force on {@code date} as the rates stood at the end of {@code day}: of
     * the sets made by then, the last for each from-date stands, and of those the one in force on
     * the date as {@link RateRepository#findInForce} says. Empty when none is.
     */
    static Optional<BigDecimal> inForce(List<RateChange> sets, LocalDate day, String grade, LocalDate date) {
        return inForce(sets, day, grade, date, null);
    }

    /** {@link #inForce(List, LocalDate, String, LocalDate)} for a claim: forward-only rates saved after it was added left out. */
    static Optional<BigDecimal> inForce(List<RateChange> sets, LocalDate day, String grade, LocalDate date, Long claimId) {
        Map<LocalDate, RateChange> standing = new LinkedHashMap<>();
        Optional<RateChange> undated = Optional.empty();
        for (RateChange set : sets) {
            if (!set.getGrade().equals(grade) || !set.madeBy(day)) {
                continue;
            }
            if (set.getFrom() == null) {
                undated = set.isWithdrawn() ? Optional.empty() : Optional.of(set);
            } else if (set.isWithdrawn()) {
                standing.remove(set.getFrom());
            } else {
                standing.put(set.getFrom(), set);
            }
        }
        undated.ifPresent(u -> standing.put(null, u));
        return standing.values().stream()
                .filter(r -> r.getFrom() == null || !r.getFrom().isAfter(date))
                .filter(r -> Rate.appliesTo(r.getForwardAfter(), claimId))
                .max(Comparator.comparing(RateChange::getFrom, Comparator.nullsFirst(Comparator.naturalOrder())))
                .filter(r -> r.getTo() == null || !date.isAfter(r.getTo()))
                .map(RateChange::getRate);
    }
}
