package net.officefloor.hq.app.people;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PersonAliasRepository extends JpaRepository<PersonAlias, Long> {

    /** Every alias on the sheet, in the order they were added. */
    List<PersonAlias> findBySheetIdOrderByIdAsc(String sheetId);

    /** The person's aliases, in the order they were added. */
    List<PersonAlias> findByPersonIdOrderByIdAsc(Long personId);

    /** Whether any person on the sheet has this alias, ignoring case. */
    @Query("select count(a) > 0 from PersonAlias a where a.sheetId = :sheetId and lower(a.alias) = lower(:alias)")
    boolean aliasInUse(@Param("sheetId") String sheetId, @Param("alias") String alias);

    /** The aliases on the sheet equal to this one, ignoring case, in the order they were added. */
    @Query("select a from PersonAlias a where a.sheetId = :sheetId and lower(a.alias) = lower(:alias) order by a.id")
    List<PersonAlias> findByAlias(@Param("sheetId") String sheetId, @Param("alias") String alias);
}
