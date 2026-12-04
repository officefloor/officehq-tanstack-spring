package net.officefloor.hq.app.delegation;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DelegationRepository extends JpaRepository<Delegation, Long> {

    /** The sheet's delegations, in the order made. */
    List<Delegation> findBySheetIdOrderByIdAsc(String sheetId);

    /** A user name's delegations on the sheet, most recent first. */
    List<Delegation> findBySheetIdAndUserNameOrderByIdDesc(String sheetId, String userName);
}
