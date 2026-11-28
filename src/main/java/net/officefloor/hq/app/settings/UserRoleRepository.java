package net.officefloor.hq.app.settings;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserRoleRepository extends JpaRepository<UserRole, UserRole.Key> {

    List<UserRole> findBySheetIdOrderByUserNameAsc(String sheetId);
}
