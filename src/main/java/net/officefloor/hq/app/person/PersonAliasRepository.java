package net.officefloor.hq.app.person;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PersonAliasRepository extends JpaRepository<PersonAlias, Long> {

    /** The sheet's aliases, sorted as names are compared. */
    List<PersonAlias> findBySheetIdOrderByAliasKeyAsc(String sheetId);

    /** The alias on the sheet with this key, if any. */
    Optional<PersonAlias> findBySheetIdAndAliasKey(String sheetId, String aliasKey);

    boolean existsBySheetIdAndAliasKey(String sheetId, String aliasKey);
}
