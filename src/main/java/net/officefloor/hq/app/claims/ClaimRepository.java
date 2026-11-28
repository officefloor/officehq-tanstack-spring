package net.officefloor.hq.app.claims;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ClaimRepository extends JpaRepository<Claim, Long> {

    /** The sheet's claims, newest first. */
    List<Claim> findBySheetIdOrderByIdDesc(String sheetId);

    /** A person's claims on the sheet, oldest first. */
    List<Claim> findBySheetIdAndPersonIdOrderByIdAsc(String sheetId, Long personId);

    Optional<Claim> findByIdAndSheetId(Long id, String sheetId);

    /** The sheet's claim with the given number (numbers are unique on a sheet). */
    Optional<Claim> findFirstBySheetIdAndNumber(String sheetId, Integer number);
}
