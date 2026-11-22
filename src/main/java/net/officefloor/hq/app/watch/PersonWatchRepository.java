package net.officefloor.hq.app.watch;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PersonWatchRepository extends JpaRepository<PersonWatch, Long> {

    /** The people a user watches on the sheet, in the order they started watching. */
    List<PersonWatch> findBySheetIdAndUserNameOrderByIdAsc(String sheetId, String userName);

    /** A person's watchers, in the order they started watching. */
    List<PersonWatch> findByPersonIdOrderByIdAsc(Long personId);

    Optional<PersonWatch> findByPersonIdAndUserName(Long personId, String userName);
}
