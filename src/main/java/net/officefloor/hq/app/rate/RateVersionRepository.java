package net.officefloor.hq.app.rate;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RateVersionRepository extends JpaRepository<RateVersion, Long> {

    /** The sheet's older rate versions, newest first. */
    List<RateVersion> findBySheetIdOrderByVersionNoDescIdDesc(String sheetId);
}
