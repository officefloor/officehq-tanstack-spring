package net.officefloor.hq.app.patron;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PatronageRepository extends JpaRepository<Patronage, Long> {

    /** The sheet's patronages, in the order they were named. */
    List<Patronage> findBySheetIdOrderByIdAsc(String sheetId);

    /** Whether the person already has this patron. */
    boolean existsByPersonIdAndPatronId(Long personId, Long patronId);

    /** The patrons the person names, in the order named. */
    List<Patronage> findByPersonIdOrderByIdAsc(Long personId);

    /** The links naming the person as patron, in the order named. */
    List<Patronage> findByPatronIdOrderByIdAsc(Long patronId);
}
