package net.officefloor.hq.app.person;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PersonSnapshotRepository extends JpaRepository<PersonSnapshot, Long> {

    /** The snapshot lines of these people, oldest first. */
    List<PersonSnapshot> findByPersonIdInOrderByIdAsc(Collection<Long> personIds);

    /** Remove a person's snapshot lines (they leave the sheet). */
    void deleteByPersonId(Long personId);
}
