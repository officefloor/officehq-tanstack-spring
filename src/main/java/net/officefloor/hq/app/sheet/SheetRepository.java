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

    /** Advance the sheet's last settle batch number by one, locking the sheet's row until the transaction ends. */
    @Modifying(flushAutomatically = true, clearAutomatically = false)
    @Query(value = "UPDATE sheet SET last_settle_batch = last_settle_batch + 1 WHERE id = :id", nativeQuery = true)
    int advanceSettleBatch(@Param("id") String id);

    @Query(value = "SELECT last_settle_batch FROM sheet WHERE id = :id", nativeQuery = true)
    Long lastSettleBatch(@Param("id") String id);
}
