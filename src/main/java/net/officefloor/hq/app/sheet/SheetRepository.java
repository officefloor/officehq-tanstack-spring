package net.officefloor.hq.app.sheet;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SheetRepository extends JpaRepository<Sheet, String> {

    /** The sheet, locked for update until the transaction ends. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from Sheet s where s.id = :id")
    Optional<Sheet> findLockedById(@Param("id") String id);

    /** Whether the sheet is archived, read without loading the sheet itself (empty for a new id). */
    @Query("select s.archived from Sheet s where s.id = :id")
    Optional<Boolean> findArchivedById(@Param("id") String id);

    /** The highest last claim number given out among the given sheets (null for none). */
    @Query("select max(s.lastClaimNumber) from Sheet s where s.id in :ids")
    Long maxLastClaimNumber(@Param("ids") java.util.Collection<String> ids);

    /** The highest claim number given out within a fiscal year among the given sheets (null for none). */
    @Query(value = "SELECT MAX(last_number) FROM sheet_fiscal_claim_number WHERE sheet_id IN (:ids) AND fiscal_year = :year",
            nativeQuery = true)
    Long maxLastFiscalClaimNumber(@Param("ids") java.util.Collection<String> ids, @Param("year") int year);

    /** Record the last claim number a sheet gave out within a fiscal year. */
    @org.springframework.data.jpa.repository.Modifying
    @Query(value = "MERGE INTO sheet_fiscal_claim_number (sheet_id, fiscal_year, last_number) KEY (sheet_id, fiscal_year) "
            + "VALUES (:id, :year, :number)", nativeQuery = true)
    void saveLastFiscalClaimNumber(@Param("id") String id, @Param("year") int year, @Param("number") long number);

    /** The ids of the sheets naming the given sheet as their parent (its children). */
    @Query("select s.id from Sheet s where s.parentId = :parentId order by s.id")
    List<String> findIdsByParentId(@Param("parentId") String parentId);
}
