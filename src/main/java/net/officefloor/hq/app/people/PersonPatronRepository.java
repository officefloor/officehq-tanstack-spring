package net.officefloor.hq.app.people;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PersonPatronRepository extends JpaRepository<PersonPatron, Long> {

    /** Every patron named on the sheet, in the order they were named. */
    List<PersonPatron> findBySheetIdOrderByIdAsc(String sheetId);

    boolean existsByPersonIdAndPatronId(Long personId, Long patronId);
}
