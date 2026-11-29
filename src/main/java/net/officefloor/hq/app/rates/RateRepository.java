package net.officefloor.hq.app.rates;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import net.officefloor.hq.app.people.Grade;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RateRepository extends JpaRepository<Rate, Long> {

    /** The sheet's rates, by grade. */
    List<Rate> findBySheetIdOrderByGradeAsc(String sheetId);

    List<Rate> findBySheetIdAndGrade(String sheetId, Grade grade);

    Optional<Rate> findBySheetIdAndGradeAndFromDate(String sheetId, Grade grade, LocalDate from);

    Optional<Rate> findBySheetIdAndGradeAndFromDateIsNull(String sheetId, Grade grade);

    /** The grade's rate in force on {@code on}: the one with the latest from-date on or before it (no from-date counting
     *  as the beginning of time); empty when every rate starts after it, the grade has none, or that rate's to-date is
     *  before it. */
    default Optional<Rate> inForce(String sheetId, Grade grade, LocalDate on) {
        return inForce(sheetId, grade, on, Long.MAX_VALUE);
    }

    /** {@link #inForce} for a claim added at {@code addedSeq}: a forward-only rate saved after it is passed over. */
    default Optional<Rate> inForce(String sheetId, Grade grade, LocalDate on, long addedSeq) {
        return findBySheetIdAndGrade(sheetId, grade).stream()
                .filter(r -> r.appliesOn(on) && r.appliesTo(addedSeq))
                .max(Comparator.comparing(Rate::getFrom, Comparator.nullsFirst(Comparator.naturalOrder())))
                .filter(r -> !r.endedBy(on));
    }
}
