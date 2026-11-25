package net.officefloor.hq.app.rate;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface RateRepository extends JpaRepository<Rate, Long> {

    /** The sheet's rates, by grade, then by from-date (the one with none first). */
    @Query("select r from Rate r where r.sheetId = :sheetId order by r.grade asc, r.from asc nulls first")
    List<Rate> listBySheet(String sheetId);

    /** The grade's rate with no from-date. */
    Optional<Rate> findBySheetIdAndGradeAndFromIsNull(String sheetId, String grade);

    Optional<Rate> findBySheetIdAndGradeAndFrom(String sheetId, String grade, LocalDate from);

    /** The grade's rates, latest from-date first, the one with none last. */
    @Query("select r from Rate r where r.sheetId = :sheetId and r.grade = :grade order by r.from desc nulls last")
    List<Rate> listByGrade(String sheetId, String grade);

    /** How many levels up a sheet's parents are looked to for a grade's rate. */
    int PARENT_LEVELS = 3;

    /** The sheet's parent sheet's id; null when it has none (or there is no such sheet). */
    @Query("select s.parentId from Sheet s where s.id = :sheetId")
    String parentOf(String sheetId);

    /**
     * The sheet itself, then its parent, the parent's parent, and so on, up to
     * {@link #PARENT_LEVELS} levels up (stopping early at a sheet with no parent).
     */
    default List<String> lineage(String sheetId) {
        List<String> out = new java.util.ArrayList<>();
        out.add(sheetId);
        String at = sheetId;
        for (int level = 0; level < PARENT_LEVELS; level++) {
            String parent = parentOf(at);
            if (parent == null || out.contains(parent)) break;
            out.add(parent);
            at = parent;
        }
        return out;
    }

    /**
     * The grade's rate in force on {@code date} on this sheet alone: the one with the latest
     * from-date on or before it, else the one with none; none when that rate's to-date is before
     * the date.
     */
    default Optional<Rate> ownInForce(String sheetId, String grade, LocalDate date) {
        return listByGrade(sheetId, grade).stream()
                .filter(r -> r.getFrom() == null || !r.getFrom().isAfter(date))
                .findFirst()
                .filter(r -> r.appliesThrough(date));
    }

    /**
     * The grade's rate in force on {@code date}: the sheet's own ({@link #ownInForce}); when it has
     * none, its parent's for that grade and date, then the parent's parent's, up to
     * {@link #PARENT_LEVELS} levels up.
     */
    default Optional<Rate> inForce(String sheetId, String grade, LocalDate date) {
        for (String id : lineage(sheetId)) {
            Optional<Rate> rate = ownInForce(id, grade, date);
            if (rate.isPresent()) return rate;
        }
        return Optional.empty();
    }
}
