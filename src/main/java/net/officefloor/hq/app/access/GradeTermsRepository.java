package net.officefloor.hq.app.access;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface GradeTermsRepository extends JpaRepository<GradeTerms, GradeTerms.Key> {

    List<GradeTerms> findBySheetIdOrderByGradeAsc(String sheetId);

    Optional<GradeTerms> findBySheetIdAndGrade(String sheetId, String grade);
}
