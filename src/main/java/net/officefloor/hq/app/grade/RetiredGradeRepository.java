package net.officefloor.hq.app.grade;

import java.util.List;
import net.officefloor.hq.app.person.Grade;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RetiredGradeRepository extends JpaRepository<RetiredGrade, Long> {

    List<RetiredGrade> findBySheetId(String sheetId);

    boolean existsBySheetIdAndGrade(String sheetId, Grade grade);
}
