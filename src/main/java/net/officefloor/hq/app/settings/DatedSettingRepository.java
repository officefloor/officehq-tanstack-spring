package net.officefloor.hq.app.settings;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DatedSettingRepository extends JpaRepository<DatedSetting, DatedSetting.Key> {

    /** The key's value in force on a date: the one with the latest from-date on or before it. */
    Optional<DatedSetting> findFirstBySheetIdAndKeyAndFromDateLessThanEqualOrderByFromDateDesc(String sheetId, String key,
                                                                                               LocalDate date);

    /** Every value the sheet has recorded, by key and from-date. */
    List<DatedSetting> findBySheetIdOrderByKeyAscFromDateAsc(String sheetId);
}
