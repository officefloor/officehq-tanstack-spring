package net.officefloor.hq.app.watch;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WatchRepository extends JpaRepository<Watch, Long> {

    /** The user's watches on the sheet, in the order they started. */
    List<Watch> findBySheetIdAndUserOrderByIdAsc(String sheetId, String user);

    /** Who watches the person, in the order they started watching. */
    List<Watch> findByPersonIdOrderByIdAsc(Long personId);

    Optional<Watch> findByPersonIdAndUser(Long personId, String user);
}
