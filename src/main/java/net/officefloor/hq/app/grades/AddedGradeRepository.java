package net.officefloor.hq.app.grades;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AddedGradeRepository extends JpaRepository<AddedGrade, Long> {

    List<AddedGrade> findBySheetIdOrderByIdAsc(String sheetId);

    boolean existsBySheetIdAndGrade(String sheetId, String grade);
}
