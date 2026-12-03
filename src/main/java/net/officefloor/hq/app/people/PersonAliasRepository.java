package net.officefloor.hq.app.people;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PersonAliasRepository extends JpaRepository<PersonAlias, Long> {

    List<PersonAlias> findBySheetId(String sheetId);

    List<PersonAlias> findByPersonId(Long personId);

    Optional<PersonAlias> findFirstBySheetIdAndAliasKeyOrderByIdAsc(String sheetId, String aliasKey);

    /** The first alias on the sheet with that key (one merged in by a transfer may repeat it). */
    default Optional<PersonAlias> findBySheetIdAndAliasKey(String sheetId, String aliasKey) {
        return findFirstBySheetIdAndAliasKeyOrderByIdAsc(sheetId, aliasKey);
    }
}
