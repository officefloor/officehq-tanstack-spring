package net.officefloor.hq.app.period;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RolloverRepository extends JpaRepository<Rollover, Long> {

    /** The sheet's last rollover. */
    Optional<Rollover> findFirstBySheetIdOrderByIdDesc(String sheetId);

    /** Whether the sheet's fiscal year has a rollover that was not undone. */
    boolean existsBySheetIdAndFyAndUndoneFalse(String sheetId, int fy);
}
