package net.officefloor.hq.app.people;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SheetGradeRepository extends JpaRepository<SheetGrade, Long> {

    List<SheetGrade> findBySheetIdOrderById(String sheetId);

    boolean existsBySheetIdAndGrade(String sheetId, Grade grade);
}
