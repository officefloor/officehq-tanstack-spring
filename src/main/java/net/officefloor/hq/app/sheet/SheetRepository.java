package net.officefloor.hq.app.sheet;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface SheetRepository extends JpaRepository<Sheet, String> {

    /** Moves the sheet's last claim number on by one; the row stays locked until the transaction
     *  ends, so two users opening claims at once cannot take the same number. */
    @Modifying(flushAutomatically = true, clearAutomatically = false)
    @Query("update Sheet s set s.lastClaimNumber = s.lastClaimNumber + 1 where s.id = ?1")
    int advanceClaimNumber(String id);

    /** Sets the sheet's last claim number (the tree's sequence moved on to it). */
    @Modifying(flushAutomatically = true, clearAutomatically = false)
    @Query("update Sheet s set s.lastClaimNumber = ?2 where s.id = ?1")
    int setLastClaimNumber(String id, long number);

    /** The last claim number the sheet gave out, as the store holds it now. */
    @Query("select s.lastClaimNumber from Sheet s where s.id = ?1")
    long lastClaimNumber(String id);

    /** The last number the sheet gave out in the fiscal year (FYyyyy); 0 when none. */
    @Query(value = "select coalesce(max(last_number), 0) from sheet_fiscal_number where sheet_id = ?1 and fiscal_year = ?2",
            nativeQuery = true)
    long lastFiscalNumber(String id, String fiscalYear);

    /** Sets the last number the sheet gave out in the fiscal year (FYyyyy). */
    @Modifying(flushAutomatically = true, clearAutomatically = false)
    @Query(value = "merge into sheet_fiscal_number (sheet_id, fiscal_year, last_number) key (sheet_id, fiscal_year)"
            + " values (?1, ?2, ?3)", nativeQuery = true)
    int setLastFiscalNumber(String id, String fiscalYear, long number);

    /** The ids of the sheets naming this one as their parent, in id order. */
    @Query("select s.id from Sheet s where s.parent = ?1 order by s.id")
    java.util.List<String> childIds(String id);

    /** The sheet, its row locked until the transaction ends. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from Sheet s where s.id = ?1")
    Optional<Sheet> lockById(String id);
}
