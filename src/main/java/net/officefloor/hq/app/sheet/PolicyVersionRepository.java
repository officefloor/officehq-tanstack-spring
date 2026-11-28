package net.officefloor.hq.app.sheet;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PolicyVersionRepository extends JpaRepository<PolicyVersion, Long> {

    List<PolicyVersion> findBySheetIdOrderByNumberAsc(String sheetId);

    long countBySheetId(String sheetId);
}
