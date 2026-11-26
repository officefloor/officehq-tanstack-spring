package net.officefloor.hq.app.claim;

import java.util.List;
import java.util.Optional;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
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

    List<Claim> findBySheetIdAndPersonId(String sheetId, Long personId);

    Optional<Claim> findByIdAndSheetId(Long id, String sheetId);

    /** The last place given out in a numbering series on the sheet; 0 when none yet. */
    @Query("SELECT COALESCE(MAX(c.numberSeq), 0) FROM Claim c WHERE c.sheetId = :sheetId AND c.numberSeries = :series")
    long lastSeq(@Param("sheetId") String sheetId, @Param("series") String series);

    /** The claim, locked until the transaction ends, so two status changes to it run one after the other. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM Claim c WHERE c.id = :id AND c.sheetId = :sheetId")
    Optional<Claim> lockByIdAndSheetId(@Param("id") Long id, @Param("sheetId") String sheetId);
}
