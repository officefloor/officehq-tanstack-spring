package net.officefloor.hq.app.claim;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ClaimRepository extends JpaRepository<Claim, Long> {

    /** The sheet's claims, newest first (a claim moved to another person is listed as its newest). */
    List<Claim> findBySheetIdOrderByListSeqDescIdDesc(String sheetId);

    /** The next place in the claims' list order. */
    @Query(value = "SELECT NEXT VALUE FOR claim_list_seq", nativeQuery = true)
    long nextListSeq();

    /** A person's claims on the sheet. */
    List<Claim> findBySheetIdAndPersonId(String sheetId, Long personId);

    /** The person's claim with a given number on the sheet. */
    Optional<Claim> findBySheetIdAndPersonIdAndNumber(String sheetId, Long personId, String number);

    /** The highest place given out in a period-number series on the sheet, or null for none. */
    @Query("select max(c.numberSeq) from Claim c where c.sheetId = :sheetId and c.numberSeries = :series")
    Long maxNumberSeq(@Param("sheetId") String sheetId, @Param("series") String series);

    /** The highest place a re-dated claim gave up in a period-number series on the sheet, or null for none. */
    @Query(value = "SELECT MAX(number_seq) FROM claim_number_retired WHERE sheet_id = :sheetId AND number_series = :series",
            nativeQuery = true)
    Long maxRetiredNumberSeq(@Param("sheetId") String sheetId, @Param("series") String series);

    /** Keep a period number a re-dated claim gave up, so it is never given out again. */
    @Modifying
    @Query(value = "INSERT INTO claim_number_retired (sheet_id, number_series, number_seq) VALUES (:sheetId, :series, :seq)",
            nativeQuery = true)
    void retireNumber(@Param("sheetId") String sheetId, @Param("series") String series, @Param("seq") long seq);

    /** The sheet's claims some user's open editor locks. */
    List<Claim> findBySheetIdAndLockedByIsNotNull(String sheetId);

    /** Whether a claim on the sheet carries the reference, compared without regard to case. */
    boolean existsBySheetIdAndRefIgnoreCase(String sheetId, String ref);

    /** Whether a claim on the sheet other than {@code id} carries the reference, compared without regard to case. */
    boolean existsBySheetIdAndRefIgnoreCaseAndIdNot(String sheetId, String ref, Long id);

    Optional<Claim> findByIdAndSheetId(Long id, String sheetId);
}
