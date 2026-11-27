package net.officefloor.hq.app.person;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PersonWatchRepository extends JpaRepository<PersonWatch, Long> {

    /** The person's watchers, in the order they started watching. */
    List<PersonWatch> findByPersonIdOrderByIdAsc(Long personId);

    /** What a user watches among these people. */
    List<PersonWatch> findByUserNameAndPersonIdIn(String userName, Collection<Long> personIds);

    /** Stop everyone watching the person. */
    void deleteByPersonId(Long personId);

    Optional<PersonWatch> findByPersonIdAndUserName(Long personId, String userName);
}
