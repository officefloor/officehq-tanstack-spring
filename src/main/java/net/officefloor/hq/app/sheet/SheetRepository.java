package net.officefloor.hq.app.sheet;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface SheetRepository extends JpaRepository<Sheet, String> {

    /** Advance the sheet's last claim number by one; the row stays locked until the transaction ends. */
    @Modifying(flushAutomatically = true)
    @Query(value = "UPDATE sheet SET last_claim_number = last_claim_number + 1 WHERE id = :id", nativeQuery = true)
    int advanceClaimNumber(String id);

    /** Set the sheet's last claim number; the row stays locked until the transaction ends. */
    @Modifying(flushAutomatically = true)
    @Query(value = "UPDATE sheet SET last_claim_number = :n WHERE id = :id", nativeQuery = true)
    int setLastClaimNumber(String id, long n);

    /** The highest last claim number among these sheets; 0 when none. */
    @Query(value = "SELECT COALESCE(MAX(last_claim_number), 0) FROM sheet WHERE id IN (:ids)", nativeQuery = true)
    long maxLastClaimNumber(java.util.Collection<String> ids);

    /** Advance the sheet's last settle batch number by one; the row stays locked until the transaction ends. */
    @Modifying(flushAutomatically = true)
    @Query(value = "UPDATE sheet SET last_settle_batch = last_settle_batch + 1 WHERE id = :id", nativeQuery = true)
    int advanceSettleBatch(String id);

    @Query(value = "SELECT last_settle_batch FROM sheet WHERE id = :id", nativeQuery = true)
    int lastSettleBatch(String id);

    @Query(value = "SELECT last_claim_number FROM sheet WHERE id = :id", nativeQuery = true)
    long lastClaimNumber(String id);

    /** The sheet, its row locked until the transaction ends: serialises changes that check the whole sheet. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM Sheet s WHERE s.id = :id")
    Optional<Sheet> lockById(String id);

    /** The ids of the sheets with a parent setting naming this sheet (whichever its from-date). */
    @Query(value = "SELECT DISTINCT sheet_id FROM sheet_setting WHERE setting_key = 'parent' AND setting_value = :id",
            nativeQuery = true)
    List<String> namingAsParent(String id);
}
