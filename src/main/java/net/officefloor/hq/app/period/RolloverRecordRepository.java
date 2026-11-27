package net.officefloor.hq.app.period;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RolloverRecordRepository extends JpaRepository<RolloverRecord, Long> {

    Optional<RolloverRecord> findBySheetId(String sheetId);
}
