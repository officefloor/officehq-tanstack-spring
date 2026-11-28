package net.officefloor.hq.app.crew;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CrewRepository extends JpaRepository<Crew, Long> {

    /** A sheet's crews, in the order they were added. */
    List<Crew> findBySheetIdOrderByIdAsc(String sheetId);

    Optional<Crew> findByIdAndSheetId(Long id, String sheetId);

    /** The crews a person leads. */
    List<Crew> findByLeadId(Long leadId);

    boolean existsBySheetIdAndName(String sheetId, String name);
}
