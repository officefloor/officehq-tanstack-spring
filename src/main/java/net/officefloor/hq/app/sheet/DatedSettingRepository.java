package net.officefloor.hq.app.sheet;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DatedSettingRepository extends JpaRepository<DatedSetting, Long> {

    List<DatedSetting> findBySheetIdOrderByFromAsc(String sheetId);

    Optional<DatedSetting> findBySheetIdAndKeyAndFrom(String sheetId, String key, LocalDate from);
}
