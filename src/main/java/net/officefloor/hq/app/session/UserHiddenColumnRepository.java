package net.officefloor.hq.app.session;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface UserHiddenColumnRepository extends JpaRepository<UserHiddenColumn, UserHiddenColumn.Key> {

    List<UserHiddenColumn> findBySheetIdAndUserNameOrderByColumnKey(String sheetId, String userName);

    void deleteBySheetIdAndUserName(String sheetId, String userName);
}
