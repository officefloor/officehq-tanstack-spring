package net.officefloor.hq.app.sheet;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SettingChangeRepository extends JpaRepository<SettingChange, Long> {

    /** The sheet's setting records, oldest first. */
    List<SettingChange> findBySheetIdOrderByIdAsc(String sheetId);
}
