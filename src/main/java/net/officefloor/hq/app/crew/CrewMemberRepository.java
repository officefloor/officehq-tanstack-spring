package net.officefloor.hq.app.crew;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CrewMemberRepository extends JpaRepository<CrewMember, Long> {

    /** The sheet's crew memberships, in the order they were added. */
    List<CrewMember> findBySheetIdOrderByIdAsc(String sheetId);

    boolean existsByCrewIdAndPersonId(Long crewId, Long personId);

    /** The person's crew memberships, in the order they were added. */
    List<CrewMember> findByPersonIdOrderByIdAsc(Long personId);

    java.util.Optional<CrewMember> findByCrewIdAndPersonId(Long crewId, Long personId);
}
