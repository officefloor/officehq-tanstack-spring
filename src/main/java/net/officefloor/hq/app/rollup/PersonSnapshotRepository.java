package net.officefloor.hq.app.rollup;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PersonSnapshotRepository extends JpaRepository<PersonSnapshot, Long> {

    /** The snapshots written for these people, oldest first. */
    List<PersonSnapshot> findByPersonIdInOrderByIdAsc(Collection<Long> personIds);
}
