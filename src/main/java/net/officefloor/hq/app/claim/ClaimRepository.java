package net.officefloor.hq.app.claim;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface ClaimRepository extends JpaRepository<Claim, Long> {

    /** The sheet's claims, newest first (a moved claim counting as new as it moves). */
    @Query("select c from Claim c where c.sheetId = :sheetId order by c.listed desc, c.id desc")
    List<Claim> listNewestFirst(String sheetId);

    /** The next mark in the order claims are added and forward-only rates are saved. */
    @Query(value = "select next value for claim_added_seq", nativeQuery = true)
    long nextAddedSeq();

    /** Lists the claim as the newest of its person's claims. */
    @Modifying(flushAutomatically = true)
    @Query(value = "update claim set listed = next value for claim_listed_seq where id = :id", nativeQuery = true)
    void listAsNewest(Long id);

    /** Lists the claim at a place it held before. */
    @Modifying(flushAutomatically = true, clearAutomatically = false)
    @Query(value = "update claim set listed = :listed where id = :id", nativeQuery = true)
    void setListed(Long id, Long listed);

    /** The person's claims on the sheet. */
    List<Claim> findBySheetIdAndPersonId(String sheetId, Long personId);

    /** Whether the person has a claim with the number in the status. */
    boolean existsBySheetIdAndPersonIdAndNumberAndStatus(String sheetId, Long personId, String number,
            ClaimStatus status);

    /** The last place given out in a numbering series of the sheet; null before the first. */
    @Query("select max(c.numberSeq) from Claim c where c.sheetId = :sheetId and c.numberSeries = :series")
    Integer lastInSeries(String sheetId, String series);

    /** Whether a claim on the sheet carries the reference key. */
    boolean existsBySheetIdAndRefKey(String sheetId, String refKey);

    /** Whether a claim on the sheet other than the one given carries the reference key. */
    boolean existsBySheetIdAndRefKeyAndIdNot(String sheetId, String refKey, Long id);

    Optional<Claim> findByIdAndSheetIdAndPersonId(Long id, String sheetId, Long personId);

}
