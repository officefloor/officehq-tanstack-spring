package net.officefloor.hq.app.sheet;

import java.util.List;
import java.util.Optional;
import net.officefloor.hq.app.person.Grade;
import org.springframework.data.jpa.repository.JpaRepository;

public interface GradeTermsRepository extends JpaRepository<GradeTerms, Long> {

    List<GradeTerms> findBySheetId(String sheetId);

    Optional<GradeTerms> findBySheetIdAndGrade(String sheetId, Grade grade);
}
