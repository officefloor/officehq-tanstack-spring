package net.officefloor.hq.app.columns;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface HiddenColumnRepository extends JpaRepository<HiddenColumn, Long> {

    List<HiddenColumn> findBySheetIdAndUserName(String sheetId, String userName);

    Optional<HiddenColumn> findBySheetIdAndUserNameAndColumnName(String sheetId, String userName, String columnName);
}
