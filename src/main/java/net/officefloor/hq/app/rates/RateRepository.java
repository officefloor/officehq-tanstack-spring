package net.officefloor.hq.app.rates;

import java.util.List;
import java.util.Optional;
import net.officefloor.hq.app.people.Grade;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RateRepository extends JpaRepository<Rate, Rate.Key> {

    /** The sheet's rates, by grade. */
    List<Rate> findBySheetIdOrderByGradeAsc(String sheetId);

    Optional<Rate> findBySheetIdAndGrade(String sheetId, Grade grade);
}
