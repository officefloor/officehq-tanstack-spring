package net.officefloor.hq.app.sheet;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SheetRepository extends JpaRepository<Sheet, String> {

    /**
     * Advance the sheet's last claim number by one. The update locks the sheet's row until the
     * transaction ends, so claims opened at the same moment take their numbers one after the other.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = false)
    @Query(value = "UPDATE sheet SET last_claim_number = last_claim_number + 1 WHERE id = :id", nativeQuery = true)
    int advanceClaimNumber(@Param("id") String id);

    @Query(value = "SELECT last_claim_number FROM sheet WHERE id = :id", nativeQuery = true)
    long lastClaimNumber(@Param("id") String id);

    /**
     * Lock the rows of these sheets until the transaction ends (a no-op update), so claims opened at the
     * same moment anywhere in a tree of sheets take their numbers one after the other.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = false)
    @Query(value = "UPDATE sheet SET last_claim_number = last_claim_number WHERE id IN (:ids)", nativeQuery = true)
    int lockClaimNumbers(@Param("ids") java.util.Collection<String> ids);

    /** The last claim number given out on any of these sheets (0 when none). */
    @Query(value = "SELECT COALESCE(MAX(last_claim_number), 0) FROM sheet WHERE id IN (:ids)", nativeQuery = true)
    long lastClaimNumberOf(@Param("ids") java.util.Collection<String> ids);

    /** Record the last claim number the sheet gave out. */
    @Modifying(flushAutomatically = true, clearAutomatically = false)
    @Query(value = "UPDATE sheet SET last_claim_number = :number WHERE id = :id", nativeQuery = true)
    int setLastClaimNumber(@Param("id") String id, @Param("number") long number);

    /** The last claim number given out in the fiscal year on any of these sheets (0 when none). */
    @Query(value = "SELECT COALESCE(MAX(last_number), 0) FROM sheet_fy_claim_number"
            + " WHERE sheet_id IN (:ids) AND fiscal_year = :fy", nativeQuery = true)
    long lastFiscalClaimNumberOf(@Param("ids") java.util.Collection<String> ids, @Param("fy") String fy);

    /** Record the last claim number the sheet gave out in the fiscal year. */
    @Modifying(flushAutomatically = true, clearAutomatically = false)
    @Query(value = "MERGE INTO sheet_fy_claim_number (sheet_id, fiscal_year, last_number) KEY (sheet_id, fiscal_year)"
            + " VALUES (:id, :fy, :number)", nativeQuery = true)
    int setLastFiscalClaimNumber(@Param("id") String id, @Param("fy") String fy, @Param("number") long number);

    /** Advance the sheet's last settle batch number by one, locking the sheet's row until the transaction ends. */
    @Modifying(flushAutomatically = true, clearAutomatically = false)
    @Query(value = "UPDATE sheet SET last_settle_batch = last_settle_batch + 1 WHERE id = :id", nativeQuery = true)
    int advanceSettleBatch(@Param("id") String id);

    @Query(value = "SELECT last_settle_batch FROM sheet WHERE id = :id", nativeQuery = true)
    Long lastSettleBatch(@Param("id") String id);
}
