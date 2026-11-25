package net.officefloor.hq.app.person;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PersonRepository extends JpaRepository<Person, Long> {

    /** The sheet's people in list order: by their position in the list. */
    List<Person> findBySheetIdOrderByPositionAscIdAsc(String sheetId);

    /** The position after everyone's on the sheet: where a new person goes (the end of the list). */
    @org.springframework.data.jpa.repository.Query(
            "select coalesce(max(p.position), 0) + 1 from Person p where p.sheetId = :sheetId")
    long nextPosition(@org.springframework.data.repository.query.Param("sheetId") String sheetId);

    Optional<Person> findByIdAndSheetId(Long id, String sheetId);

    /** The sheet's people with this name, compared without regard to case. */
    List<Person> findBySheetIdAndNameIgnoreCase(String sheetId, String name);

    /** The sheet's people with this alias, compared without regard to case. */
    @org.springframework.data.jpa.repository.Query(
            "select distinct p from Person p join p.aliases a where p.sheetId = :sheetId and lower(a) = lower(:alias)")
    List<Person> findBySheetIdAndAlias(@org.springframework.data.repository.query.Param("sheetId") String sheetId,
                                       @org.springframework.data.repository.query.Param("alias") String alias);

    /** The sheet's person going by {@code text}, as a name first, else as an alias (ignoring case). */
    default Optional<Person> findBySheetIdAndNameOrAlias(String sheetId, String text) {
        return findBySheetIdAndNameIgnoreCase(sheetId, text).stream().findFirst()
                .or(() -> findBySheetIdAndAlias(sheetId, text).stream().findFirst());
    }

    /** The sheet's people with this contact. */
    List<Person> findBySheetIdAndContact(String sheetId, String contact);
}
