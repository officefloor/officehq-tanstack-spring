package net.officefloor.hq.app.person;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface PersonRepository extends JpaRepository<Person, Long> {

    /** The sheet's people in list order: by position, then in the order they were added. */
    List<Person> findBySheetIdOrderByListPositionAscIdAsc(String sheetId);

    /** The highest position on the sheet's list; 0 when it has no one. */
    @Query("select coalesce(max(p.listPosition), 0) from Person p where p.sheetId = ?1")
    int maxListPosition(String sheetId);

    /** The person on the sheet with this name key (trimmed, lower-cased name), if any. */
    Optional<Person> findBySheetIdAndNameKey(String sheetId, String nameKey);

    /** The people on the sheet with this contact (as stored). */
    List<Person> findBySheetIdAndContact(String sheetId, String contact);

    /** The people on the sheet with an alias of this key (trimmed, lower-cased alias). */
    @Query("select p from Person p join p.aliases a where p.sheetId = ?1 and a.aliasKey = ?2")
    List<Person> findBySheetIdAndAliasKey(String sheetId, String aliasKey);

    /** The person on the sheet known by this name or alias (compared as names are), if any. */
    default Optional<Person> findBySheetIdAndNameOrAlias(String sheetId, String name) {
        String key = Person.keyOf(name);
        return findBySheetIdAndNameKey(sheetId, key)
                .or(() -> findBySheetIdAndAliasKey(sheetId, key).stream().findFirst());
    }

    /** The people on any of the sheets. */
    List<Person> findBySheetIdIn(java.util.Collection<String> sheetIds);

    Optional<Person> findByIdAndSheetId(Long id, String sheetId);
}
