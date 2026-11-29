package net.officefloor.hq.app.sheet;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SheetRepository extends JpaRepository<Sheet, String> {

    /** Lock the sheet row until the transaction ends, so changes checked against the whole sheet are taken one at a time. */
    @Query(value = "SELECT id FROM sheet WHERE id = :id FOR UPDATE", nativeQuery = true)
    String lockById(@Param("id") String id);

    /** Take the sheet's next claim number: locks the sheet row until the transaction ends. */
    @Modifying
    @Query(value = "UPDATE sheet SET last_claim_number = last_claim_number + 1 WHERE id = :id", nativeQuery = true)
    int incrementClaimNumber(@Param("id") String id);

    @Query(value = "SELECT last_claim_number FROM sheet WHERE id = :id", nativeQuery = true)
    int lastClaimNumber(@Param("id") String id);

    /** Set the sheet's last claim number given (the caller holds the sheet row's lock). */
    @Modifying
    @Query(value = "UPDATE sheet SET last_claim_number = :n WHERE id = :id", nativeQuery = true)
    int setLastClaimNumber(@Param("id") String id, @Param("n") int n);

    /** Take the sheet's next settle batch number: locks the sheet row until the transaction ends. */
    @Modifying
    @Query(value = "UPDATE sheet SET last_settle_batch = last_settle_batch + 1 WHERE id = :id", nativeQuery = true)
    int incrementSettleBatch(@Param("id") String id);

    @Query(value = "SELECT last_settle_batch FROM sheet WHERE id = :id", nativeQuery = true)
    int lastSettleBatch(@Param("id") String id);

    /** The last claim number the sheet gave out within fiscal year {@code fy}; null when none. */
    @Query(value = "SELECT last_number FROM sheet_fy_claim_number WHERE sheet_id = :id AND fiscal_year = :fy", nativeQuery = true)
    Integer lastFiscalClaimNumber(@Param("id") String id, @Param("fy") int fy);

    /** Set the last claim number the sheet gave out within fiscal year {@code fy} (the caller holds the sheet row's lock). */
    @Modifying
    @Query(value = "MERGE INTO sheet_fy_claim_number (sheet_id, fiscal_year, last_number) KEY (sheet_id, fiscal_year)"
            + " VALUES (:id, :fy, :n)", nativeQuery = true)
    int setLastFiscalClaimNumber(@Param("id") String id, @Param("fy") int fy, @Param("n") int n);
}
