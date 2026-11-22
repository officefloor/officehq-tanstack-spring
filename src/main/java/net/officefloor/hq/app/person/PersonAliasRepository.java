package net.officefloor.hq.app.person;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PersonAliasRepository extends JpaRepository<PersonAlias, Long> {

    /** The sheet's aliases, sorted as names are compared. */
    List<PersonAlias> findBySheetIdOrderByAliasKeyAscIdAsc(String sheetId);

    /** The alias on the sheet with this key, if any. */
    Optional<PersonAlias> findFirstBySheetIdAndAliasKeyOrderByIdAsc(String sheetId, String aliasKey);

    /** The person's aliases, in the order they were added. */
    List<PersonAlias> findBySheetIdAndPersonIdOrderByIdAsc(String sheetId, Long personId);

    boolean existsBySheetIdAndAliasKey(String sheetId, String aliasKey);
}
