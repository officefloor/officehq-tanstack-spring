package net.officefloor.hq.app.rates;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RateRepository extends JpaRepository<Rate, Long> {

    List<Rate> findBySheetIdOrderByGradeAsc(String sheetId);

    List<Rate> findBySheetIdAndGrade(String sheetId, String grade);

    /** The grade's rate with exactly this from-date (null: the one with none). */
    default Optional<Rate> findExact(String sheetId, String grade, LocalDate from) {
        return findBySheetIdAndGrade(sheetId, grade).stream()
                .filter(r -> java.util.Objects.equals(r.getFrom(), from))
                .findFirst();
    }

    /**
     * The grade's rate in force on a date: the one whose from-date is the latest on or before it,
     * a rate with no from-date applying from the beginning of time; empty when none applies, or when
     * that rate's to-date is before the date (an earlier rate does not take over again).
     */
    default Optional<Rate> findInForce(String sheetId, String grade, LocalDate date) {
        return findInForce(sheetId, grade, date, null);
    }

    /**
     * {@link #findInForce(String, String, LocalDate)} for a claim: a forward-only rate saved after
     * the claim was added does not apply to it (null claim: any claim).
     */
    default Optional<Rate> findInForce(String sheetId, String grade, LocalDate date, Long claimId) {
        return findBySheetIdAndGrade(sheetId, grade).stream()
                .filter(r -> r.appliesOn(date) && r.appliesTo(claimId))
                .max(Comparator.comparing(Rate::getFrom, Comparator.nullsFirst(Comparator.naturalOrder())))
                .filter(r -> !r.endedBy(date));
    }
}
