package net.officefloor.hq.app.person;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PersonRepository extends JpaRepository<Person, Long> {

    /** The people on a sheet, in list order (by position). */
    List<Person> findBySheetIdOrderByPositionAscIdAsc(String sheetId);

    /** The position after the last person on the sheet: where a new person goes. */
    @Query("select coalesce(max(p.position), 0) + 1 from Person p where p.sheetId = :sheetId")
    long nextPosition(@Param("sheetId") String sheetId);

    /** Set a person's position without raising their version (their editor does not save it). */
    @org.springframework.data.jpa.repository.Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update Person p set p.position = :position where p.id = :id")
    void setPosition(@Param("id") Long id, @Param("position") long position);

    Optional<Person> findByIdAndSheetId(Long id, String sheetId);

    /** The person, locked for update until the transaction ends. */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Person p where p.id = :id")
    Optional<Person> findForUpdate(@Param("id") Long id);

    /** The person on the sheet with this name, compared without regard to case. */
    Optional<Person> findBySheetIdAndNameIgnoreCase(String sheetId, String name);

    /** Whether a name is in use on the sheet, compared without regard to case. */
    boolean existsBySheetIdAndNameIgnoreCase(String sheetId, String name);

    /** Whether a name is in use on the sheet by someone other than this person, ignoring case. */
    boolean existsBySheetIdAndNameIgnoreCaseAndIdNot(String sheetId, String name, Long id);

    /** Whether a contact is held by someone on the sheet. */
    boolean existsBySheetIdAndContact(String sheetId, String contact);

    /** Whether a contact is held by someone on the sheet other than this person. */
    boolean existsBySheetIdAndContactAndIdNot(String sheetId, String contact, Long id);

    /** The person on the sheet with this name or alias, compared without regard to case. */
    @Query("select distinct p from Person p left join p.aliases a where p.sheetId = :sheetId"
            + " and (lower(p.name) = lower(:name) or lower(a.alias) = lower(:name))")
    List<Person> findAllBySheetIdAndNameOrAlias(@Param("sheetId") String sheetId, @Param("name") String name);

    default Optional<Person> findBySheetIdAndNameOrAlias(String sheetId, String name) {
        return findAllBySheetIdAndNameOrAlias(sheetId, name).stream().findFirst();
    }

    /** Whether a name is an alias of anyone on the sheet (but the given person, when one is given). */
    @Query("select count(a) > 0 from Person p join p.aliases a where p.sheetId = :sheetId"
            + " and lower(a.alias) = lower(:name) and (:id is null or p.id <> :id)")
    boolean aliasInUse(@Param("sheetId") String sheetId, @Param("name") String name, @Param("id") Long id);

    /** The names (lower-cased) of everyone on these sheets but the given person (none: no one excluded). */
    @Query("select lower(p.name) from Person p where p.sheetId in :sheetIds and (:id is null or p.id <> :id)")
    List<String> lowerNamesOn(@Param("sheetIds") java.util.Collection<String> sheetIds, @Param("id") Long id);

    /** The aliases (lower-cased) of everyone on these sheets but the given person (none: no one excluded). */
    @Query("select lower(a.alias) from Person p join p.aliases a where p.sheetId in :sheetIds"
            + " and (:id is null or p.id <> :id)")
    List<String> lowerAliasesOn(@Param("sheetIds") java.util.Collection<String> sheetIds, @Param("id") Long id);

    /**
     * Every name and alias (lower-cased) used on these sheets, but by the given person (none: no one
     * excluded).
     */
    default java.util.Set<String> namesAndAliasesOn(java.util.Collection<String> sheetIds, Long exceptId) {
        java.util.Set<String> used = new java.util.HashSet<>();
        if (sheetIds.isEmpty()) {
            return used;
        }
        used.addAll(lowerNamesOn(sheetIds, exceptId));
        used.addAll(lowerAliasesOn(sheetIds, exceptId));
        return used;
    }
}
