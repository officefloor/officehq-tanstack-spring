package net.officefloor.hq.app.crew;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CrewMemberRepository extends JpaRepository<CrewMember, Long> {

    /** A sheet's crew members, in the order they were added. */
    List<CrewMember> findBySheetIdOrderByIdAsc(String sheetId);

    /** A person's crew memberships. */
    List<CrewMember> findByPersonIdOrderByIdAsc(Long personId);

    java.util.Optional<CrewMember> findByCrewIdAndPersonId(Long crewId, Long personId);

    boolean existsByCrewIdAndPersonId(Long crewId, Long personId);
}
