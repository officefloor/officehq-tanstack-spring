package net.officefloor.hq.app.sheet;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DatedSettingChangeRepository extends JpaRepository<DatedSettingChange, Long> {

    /** The sheet's dated setting changes, in the order they were made. */
    List<DatedSettingChange> findBySheetIdOrderByIdAsc(String sheetId);
}
