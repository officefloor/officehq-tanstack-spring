package net.officefloor.hq.app.access;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PermissionRepository extends JpaRepository<Permission, Permission.Key> {

    List<Permission> findBySheetId(String sheetId);

    Optional<Permission> findBySheetIdAndAction(String sheetId, String action);
}
