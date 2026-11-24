package net.officefloor.hq.app.claim;

import java.util.List;
import java.util.Optional;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface ClaimRepository extends JpaRepository<Claim, Long> {

    /** The sheet's claims, newest first. */
    List<Claim> findBySheetIdOrderByIdDesc(String sheetId);

    /** The sheet's claims as listed: newest first by list order (a reassigned claim is listed as
     *  its new person's newest). */
    List<Claim> findBySheetIdOrderByListOrderDesc(String sheetId);

    /** The highest list order of the sheet's claims; 0 with none. */
    @Query("select coalesce(max(c.listOrder), 0) from Claim c where c.sheetId = ?1")
    long maxListOrder(String sheetId);

    /** A person's claims, newest first. */
    List<Claim> findBySheetIdAndPersonIdOrderByIdDesc(String sheetId, Long personId);

    Optional<Claim> findByIdAndSheetId(Long id, String sheetId);

    /** The claim, locked until the transaction ends, so two status changes cannot both pass the check. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Claim c where c.id = ?1 and c.sheetId = ?2")
    Optional<Claim> findForUpdate(Long id, String sheetId);
}
