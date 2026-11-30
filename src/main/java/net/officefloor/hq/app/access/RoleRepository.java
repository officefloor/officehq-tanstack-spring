package net.officefloor.hq.app.access;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RoleRepository extends JpaRepository<RoleAssignment, RoleAssignment.Key> {

    /** The sheet's role assignments, by user name. */
    List<RoleAssignment> findBySheetIdOrderByUserAsc(String sheetId);

    Optional<RoleAssignment> findBySheetIdAndUser(String sheetId, String user);
}
