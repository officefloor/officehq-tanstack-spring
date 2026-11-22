package net.officefloor.hq.app.patron;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PatronRepository extends JpaRepository<Patron, Long> {

    /** The sheet's patrons, in the order they were named. */
    List<Patron> findBySheetIdOrderByIdAsc(String sheetId);

    /** The patrons the person names, in the order named. */
    List<Patron> findByPersonIdOrderByIdAsc(Long personId);

    /** The namings of the person as a patron, in the order named. */
    List<Patron> findByPatronIdOrderByIdAsc(Long patronId);

    boolean existsByPersonIdAndPatronId(Long personId, Long patronId);
}
