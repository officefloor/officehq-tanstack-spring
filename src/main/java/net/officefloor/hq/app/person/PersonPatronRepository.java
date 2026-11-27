package net.officefloor.hq.app.person;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PersonPatronRepository extends JpaRepository<PersonPatron, Long> {

    /** The patrons named by any of these people. */
    List<PersonPatron> findByPersonIdIn(Collection<Long> personIds);

    boolean existsByPersonIdAndPatronId(Long personId, Long patronId);
}
