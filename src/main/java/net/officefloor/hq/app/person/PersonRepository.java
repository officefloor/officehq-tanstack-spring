package net.officefloor.hq.app.person;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PersonRepository extends JpaRepository<Person, Long> {

    /** The sheet's people in the order they were added. */
    List<Person> findBySheetIdOrderByIdAsc(String sheetId);

    /** Whether a person on the sheet already goes by this name (in its compared form). */
    boolean existsBySheetIdAndNameKey(String sheetId, String nameKey);

    /** Whether a person other than this one on the sheet already goes by this name. */
    boolean existsBySheetIdAndNameKeyAndIdNot(String sheetId, String nameKey, Long id);

    /** Whether a person on the sheet already has this contact (in its stored form). */
    boolean existsBySheetIdAndContact(String sheetId, String contact);

    /** Whether a person other than this one on the sheet already has this contact. */
    boolean existsBySheetIdAndContactAndIdNot(String sheetId, String contact, Long id);

    Optional<Person> findByIdAndSheetId(Long id, String sheetId);

    /** The person on the sheet who goes by this name (in its compared form). */
    Optional<Person> findBySheetIdAndNameKey(String sheetId, String nameKey);
}
