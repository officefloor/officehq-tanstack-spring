package net.officefloor.hq.app.person;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PersonWatchRepository extends JpaRepository<PersonWatch, Long> {

    /** The sheet's watches, in the order they were started. */
    List<PersonWatch> findBySheetIdOrderByIdAsc(String sheetId);

    /** The person's watchers, in the order they started watching. */
    List<PersonWatch> findByPersonIdOrderByIdAsc(Long personId);

    List<PersonWatch> findByPersonId(Long personId);

    Optional<PersonWatch> findByPersonIdAndUser(Long personId, String user);
}
