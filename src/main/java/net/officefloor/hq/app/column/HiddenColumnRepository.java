package net.officefloor.hq.app.column;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface HiddenColumnRepository extends JpaRepository<HiddenColumn, Long> {

    List<HiddenColumn> findBySheetIdAndUserOrderByIdAsc(String sheetId, String user);

    Optional<HiddenColumn> findBySheetIdAndUserAndColumn(String sheetId, String user, String column);
}
