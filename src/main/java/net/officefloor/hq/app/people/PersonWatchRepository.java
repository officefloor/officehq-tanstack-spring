package net.officefloor.hq.app.people;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PersonWatchRepository extends JpaRepository<PersonWatch, Long> {

    /** The people on the sheet the user watches. */
    List<PersonWatch> findBySheetIdAndUserName(String sheetId, String userName);

    /** Who watches the person, in the order they started watching. */
    List<PersonWatch> findBySheetIdAndPersonIdOrderByIdAsc(String sheetId, Long personId);

    Optional<PersonWatch> findByPersonIdAndUserName(Long personId, String userName);
}
