package net.officefloor.hq.app.access;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SheetRoleRepository extends JpaRepository<SheetRole, SheetRole.Key> {

    /** The sheet's roles, by user name. */
    List<SheetRole> findBySheetIdOrderByUserNameAsc(String sheetId);
}
