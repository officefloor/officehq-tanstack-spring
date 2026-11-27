package net.officefloor.hq.app.person;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PersonPatronRepository extends JpaRepository<PersonPatron, Long> {

    /** The patrons named by any of these people, in the order named. */
    List<PersonPatron> findByPersonIdInOrderByIdAsc(Collection<Long> personIds);

    /** The patrons a person has named, in the order named. */
    List<PersonPatron> findByPersonIdOrderByIdAsc(Long personId);

    /** Every naming of this person as a patron, in the order named. */
    List<PersonPatron> findByPatronIdOrderByIdAsc(Long patronId);

    boolean existsByPersonIdAndPatronId(Long personId, Long patronId);
}
