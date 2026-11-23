package net.officefloor.hq.app.crew;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CrewRepository extends JpaRepository<Crew, Long> {

    /** The sheet's crews, by name. */
    List<Crew> findBySheetIdOrderByNameAsc(String sheetId);

    Optional<Crew> findBySheetIdAndName(String sheetId, String name);

    boolean existsBySheetIdAndName(String sheetId, String name);

    /** The crews a person leads. */
    List<Crew> findByLeadPersonId(Long leadPersonId);
}
