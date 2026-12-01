package net.officefloor.hq.app.people;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PersonPatronRepository extends JpaRepository<PersonPatron, Long> {

    List<PersonPatron> findBySheetId(String sheetId);

    boolean existsByPersonIdAndPatronId(Long personId, Long patronId);
}
