package net.officefloor.hq.app.crews;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CrewMemberRepository extends JpaRepository<CrewMember, Long> {

    /** The sheet's crew members, in the order they were added. */
    List<CrewMember> findBySheetIdOrderByIdAsc(String sheetId);

    List<CrewMember> findByCrewIdIn(List<Long> crewIds);

    boolean existsByCrewIdAndPersonId(Long crewId, Long personId);
}
