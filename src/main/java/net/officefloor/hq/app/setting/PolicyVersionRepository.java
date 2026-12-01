package net.officefloor.hq.app.setting;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PolicyVersionRepository extends JpaRepository<PolicyVersion, PolicyVersion.Key> {

    /** The sheet's policy versions, in the order made. */
    List<PolicyVersion> findBySheetIdOrderByNumberAsc(String sheetId);

    long countBySheetId(String sheetId);
}
