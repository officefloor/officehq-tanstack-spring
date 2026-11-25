package net.officefloor.hq.app.person;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PersonRepository extends JpaRepository<Person, Long> {

    /** The sheet's people in the order they were added. */
    List<Person> findBySheetIdOrderByIdAsc(String sheetId);

    Optional<Person> findByIdAndSheetId(Long id, String sheetId);

    /** The sheet's people with this name, compared without regard to case. */
    List<Person> findBySheetIdAndNameIgnoreCase(String sheetId, String name);

    /** The sheet's people with this contact. */
    List<Person> findBySheetIdAndContact(String sheetId, String contact);
}
