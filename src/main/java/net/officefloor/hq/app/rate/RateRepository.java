package net.officefloor.hq.app.rate;

import java.math.BigDecimal;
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

    /** A rate's older versions, newest first. */
    @Query("select v from RateVersion v where v.rateId = :rateId order by v.version desc")
    List<RateVersion> olderVersions(Long rateId);

    /** The claim sequence's next value: anything added after this has a larger number. */
    @Query(value = "select next value for claim_added_seq", nativeQuery = true)
    Long nextClaimSeq();

    /** How many levels up a sheet's parents are looked to for a grade's rate. */
    int PARENT_LEVELS = 3;

    /** The sheet's parent sheet's id; null when it has none (or there is no such sheet). */
    @Query("select s.parentId from Sheet s where s.id = :sheetId")
    String parentOf(String sheetId);

    /** The sheet this one was cloned from; null when it is not a clone. */
    @Query("select s.clonedFrom from Sheet s where s.id = :sheetId")
    String sourceOf(String sheetId);

    /**
     * The sheets a grade's rate is looked for on, in order: the sheet itself, then its parent, the
     * parent's parent, and so on, up to {@link #PARENT_LEVELS} levels up (stopping early at a sheet
     * with no parent); then, when the sheet was cloned, the sheet it was cloned from and that
     * sheet's parents and source in the same way, and so on. A sheet already in the line ends it.
     */
    default List<String> lineage(String sheetId) {
        List<String> out = new java.util.ArrayList<>();
        String base = sheetId;
        while (base != null && !out.contains(base)) {
            out.add(base);
            String at = base;
            for (int level = 0; level < PARENT_LEVELS; level++) {
                String parent = parentOf(at);
                if (parent == null || out.contains(parent)) break;
                out.add(parent);
                at = parent;
            }
            base = sourceOf(base);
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
     * The grade's rate percent for a claim dated {@code date} and added under {@code addedSeq}, on
     * this sheet alone: as {@link #ownInForce}, but a forward-only version saved after the claim was
     * added is passed over for the version before it (and a rate with no version that applies to
     * the claim is passed over for the one with the next-latest from-date).
     */
    default Optional<BigDecimal> ownForClaim(String sheetId, String grade, LocalDate date, Long addedSeq) {
        for (Rate r : listByGrade(sheetId, grade)) {
            if (r.getFrom() != null && r.getFrom().isAfter(date)) continue;
            if (Rate.appliesToClaim(r.getForwardAfter(), addedSeq)) {
                return r.appliesThrough(date) ? Optional.of(r.getPct()) : Optional.empty();
            }
            for (RateVersion v : olderVersions(r.getId())) {
                if (Rate.appliesToClaim(v.getForwardAfter(), addedSeq)) {
                    return v.appliesThrough(date) ? Optional.of(v.getPct()) : Optional.empty();
                }
            }
        }
        return Optional.empty();
    }

    /**
     * The grade's rate percent for a claim dated {@code date} and added under {@code addedSeq}
     * ({@link #ownForClaim}), looking up the sheet's parents and clone source as {@link #inForce} does.
     */
    default Optional<BigDecimal> forClaim(String sheetId, String grade, LocalDate date, Long addedSeq) {
        for (String id : lineage(sheetId)) {
            Optional<BigDecimal> pct = ownForClaim(id, grade, date, addedSeq);
            if (pct.isPresent()) return pct;
        }
        return Optional.empty();
    }

    /**
     * The grade's rate in force on {@code date}: the sheet's own ({@link #ownInForce}); when it has
     * none, its parent's for that grade and date, then the parent's parent's, up to
     * {@link #PARENT_LEVELS} levels up; then the clone source's, and so on ({@link #lineage}).
     */
    default Optional<Rate> inForce(String sheetId, String grade, LocalDate date) {
        for (String id : lineage(sheetId)) {
            Optional<Rate> rate = ownInForce(id, grade, date);
            if (rate.isPresent()) return rate;
        }
        return Optional.empty();
    }
}
