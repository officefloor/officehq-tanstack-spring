package net.officefloor.hq.app.claim;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ClaimRepository extends JpaRepository<Claim, Long> {

    /** The sheet's claims, newest first. */
    List<Claim> findBySheetIdOrderByIdDesc(String sheetId);

    /** A person's claims on the sheet. */
    List<Claim> findBySheetIdAndPersonId(String sheetId, Long personId);

    /** The person's claim with a given number on the sheet. */
    Optional<Claim> findBySheetIdAndPersonIdAndNumber(String sheetId, Long personId, Long number);

    Optional<Claim> findByIdAndSheetId(Long id, String sheetId);
}
