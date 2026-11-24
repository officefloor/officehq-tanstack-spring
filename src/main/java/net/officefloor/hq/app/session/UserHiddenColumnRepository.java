package net.officefloor.hq.app.session;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserHiddenColumnRepository extends JpaRepository<UserHiddenColumn, UserHiddenColumn.Key> {

    List<UserHiddenColumn> findByIdUserOrderByIdColumn(String user);
}
