package net.officefloor.hq.app.rates;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RateRepository extends JpaRepository<Rate, Rate.Key> {

    List<Rate> findBySheetIdOrderByGradeAsc(String sheetId);
}
