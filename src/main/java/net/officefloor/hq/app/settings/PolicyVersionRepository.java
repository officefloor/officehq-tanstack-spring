package net.officefloor.hq.app.settings;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface PolicyVersionRepository extends JpaRepository<PolicyVersion, PolicyVersion.Key> {

    /** The sheet's policy versions, oldest first. */
    List<PolicyVersion> findBySheetIdOrderByNumberAsc(String sheetId);

    /** The sheet's current policy version number; 0 when it has none. */
    @Query("select coalesce(max(v.number), 0) from PolicyVersion v where v.sheetId = ?1")
    int currentOf(String sheetId);
}
