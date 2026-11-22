package net.officefloor.hq.app.rollover;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RolloverLogRepository extends JpaRepository<RolloverLog, Long> {

    /** The sheet's last rollover. */
    Optional<RolloverLog> findFirstBySheetIdOrderByIdDesc(String sheetId);
}
