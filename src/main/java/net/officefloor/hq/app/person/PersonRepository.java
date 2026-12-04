package net.officefloor.hq.app.person;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PersonRepository extends JpaRepository<Person, Long> {

    /** The sheet's people in the order they were added. */
    List<Person> findBySheetIdOrderByIdAsc(String sheetId);

    /** Whether a person on the sheet already goes by this name (in its compared form). */
    boolean existsBySheetIdAndNameKey(String sheetId, String nameKey);

    /** Whether a person other than this one on the sheet already goes by this name. */
    boolean existsBySheetIdAndNameKeyAndIdNot(String sheetId, String nameKey, Long id);

    /** Whether a person on the sheet already has this contact (in its stored form). */
    boolean existsBySheetIdAndContact(String sheetId, String contact);

    /** Whether a person other than this one on the sheet already has this contact. */
    boolean existsBySheetIdAndContactAndIdNot(String sheetId, String contact, Long id);

    Optional<Person> findByIdAndSheetId(Long id, String sheetId);

    /** The person on the sheet who goes by this name (in its compared form). */
    Optional<Person> findBySheetIdAndNameKey(String sheetId, String nameKey);

    /** The people on the sheet who go by this name (in its compared form), as their name or an alias. */
    @Query("select distinct p from Person p left join p.aliases a where p.sheetId = :sheetId"
            + " and (p.nameKey = :key or a.aliasKey = :key) order by p.id")
    List<Person> findGoingBy(@Param("sheetId") String sheetId, @Param("key") String key);

    /** Whether a person on the sheet has this alias (in its compared form). */
    @Query("select count(p) > 0 from Person p join p.aliases a where p.sheetId = :sheetId and a.aliasKey = :key")
    boolean existsAlias(@Param("sheetId") String sheetId, @Param("key") String key);

    /** The person on the sheet who goes by this name (in its compared form), as their name or an alias. */
    default Optional<Person> findOneGoingBy(String sheetId, String key) {
        return findGoingBy(sheetId, key).stream().findFirst();
    }
}
