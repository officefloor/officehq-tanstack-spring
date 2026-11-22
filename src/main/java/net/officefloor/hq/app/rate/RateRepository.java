package net.officefloor.hq.app.rate;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import net.officefloor.hq.app.person.Grade;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RateRepository extends JpaRepository<Rate, Long> {

    List<Rate> findBySheetId(String sheetId);

    Optional<Rate> findBySheetIdAndGradeAndFrom(String sheetId, Grade grade, LocalDate from);

    Optional<Rate> findBySheetIdAndGradeAndFromIsNull(String sheetId, Grade grade);
}
