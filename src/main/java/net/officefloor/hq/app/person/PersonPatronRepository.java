package net.officefloor.hq.app.person;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PersonPatronRepository extends JpaRepository<PersonPatron, Long> {

    List<PersonPatron> findBySheetId(String sheetId);

    /** The sheet's patron links, in the order they were made. */
    List<PersonPatron> findBySheetIdOrderByIdAsc(String sheetId);

    /** The patrons the person has named, in the order they were named. */
    List<PersonPatron> findByPersonIdOrderByIdAsc(Long personId);

    /** The links naming the person as patron, in the order they were made. */
    List<PersonPatron> findByPatronIdOrderByIdAsc(Long patronId);

    boolean existsByPersonIdAndPatronId(Long personId, Long patronId);
}
