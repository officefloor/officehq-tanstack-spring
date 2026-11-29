package net.officefloor.hq.app.people;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface GradeRetiredRepository extends JpaRepository<GradeRetired, Long> {

    List<GradeRetired> findBySheetId(String sheetId);

    boolean existsBySheetIdAndGrade(String sheetId, Grade grade);
}
