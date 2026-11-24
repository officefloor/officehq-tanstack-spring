package net.officefloor.hq.app.person;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PersonAliasRepository extends JpaRepository<PersonAlias, Long> {

    /** The sheet's aliases in the order they were added. */
    List<PersonAlias> findBySheetIdOrderByIdAsc(String sheetId);

    /** Whether a person on the sheet already goes by this (trimmed) alias, ignoring case. */
    boolean existsBySheetIdAndAliasIgnoreCase(String sheetId, String alias);

    /** The alias on the sheet matching this (trimmed) text, ignoring case. */
    Optional<PersonAlias> findFirstBySheetIdAndAliasIgnoreCase(String sheetId, String alias);

    /** Whether a person on any of these sheets goes by this (trimmed) alias, ignoring case. */
    boolean existsBySheetIdInAndAliasIgnoreCase(java.util.Collection<String> sheetIds, String alias);

    /** The aliases on any of these sheets. */
    List<PersonAlias> findBySheetIdIn(java.util.Collection<String> sheetIds);
}
