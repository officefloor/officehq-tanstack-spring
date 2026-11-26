package net.officefloor.hq.app.claim;

import java.util.List;
import java.util.Optional;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ClaimRepository extends JpaRepository<Claim, Long> {

    /** The sheet's claims, by id, newest first. */
    List<Claim> findBySheetIdOrderByIdDesc(String sheetId);

    /** The sheet's claims as listed: newest first, a moved claim taking the place of a newly added one. */
    List<Claim> findBySheetIdOrderByListSeqDesc(String sheetId);

    /** The next place in the claim list, for a claim being added or moved. */
    @Query(value = "SELECT NEXT VALUE FOR claim_list_seq", nativeQuery = true)
    long nextListSeq();

    /** A new stamp for a claim being added, ordered with the stamps of forward-only rates. */
    @Query(value = "SELECT NEXT VALUE FOR rate_claim_seq", nativeQuery = true)
    long nextAddedSeq();

    List<Claim> findBySheetIdAndPersonId(String sheetId, Long personId);

    Optional<Claim> findByIdAndSheetId(Long id, String sheetId);

    /**
     * The last place given out in a numbering series on the sheet, counting a number retired from a
     * re-dated claim; 0 when none yet.
     */
    @Query(value = "SELECT GREATEST("
            + "COALESCE((SELECT MAX(c.number_seq) FROM claim c WHERE c.sheet_id = :sheetId AND c.number_series = :series), 0), "
            + "COALESCE((SELECT MAX(r.seq) FROM claim_number_retired r WHERE r.sheet_id = :sheetId AND r.series = :series), 0))",
            nativeQuery = true)
    long lastSeq(@Param("sheetId") String sheetId, @Param("series") String series);

    /** Retire a claim's number in a series, so it is never given out again. */
    @Modifying
    @Query(value = "INSERT INTO claim_number_retired (sheet_id, series, seq) VALUES (:sheetId, :series, :seq)",
            nativeQuery = true)
    void retireNumber(@Param("sheetId") String sheetId, @Param("series") String series, @Param("seq") long seq);

    /** The claim, locked until the transaction ends, so two status changes to it run one after the other. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM Claim c WHERE c.id = :id AND c.sheetId = :sheetId")
    Optional<Claim> lockByIdAndSheetId(@Param("id") Long id, @Param("sheetId") String sheetId);

    /** The sheet's claims an open editor locks. */
    List<Claim> findBySheetIdAndLockedByIsNotNull(String sheetId);

    /** Whether a claim on the sheet carries the reference, compared without regard to case. */
    boolean existsBySheetIdAndRefIgnoreCase(String sheetId, String ref);

    /** Whether a claim on the sheet other than the one given carries the reference, compared without regard to case. */
    boolean existsBySheetIdAndRefIgnoreCaseAndIdNot(String sheetId, String ref, Long id);
}
