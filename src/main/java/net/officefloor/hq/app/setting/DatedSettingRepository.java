package net.officefloor.hq.app.setting;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DatedSettingRepository extends JpaRepository<DatedSetting, DatedSetting.Key> {

    /** The setting's values on the sheet, latest from-date first. */
    List<DatedSetting> findBySheetIdAndKeyOrderByFromDesc(String sheetId, String key);

    /** Every dated setting of the sheet. */
    List<DatedSetting> findBySheetId(String sheetId);
}
