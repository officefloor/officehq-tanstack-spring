package net.officefloor.hq.app.person;

import java.util.List;
import java.util.Optional;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

public interface PersonRepository extends JpaRepository<Person, Long> {

    /** The sheet's people in list order: by position, then in the order they were added. */
    List<Person> findBySheetIdOrderByPositionAscIdAsc(String sheetId);

    /** The highest position on the sheet, or 0 when it has no people. */
    @org.springframework.data.jpa.repository.Query("select coalesce(max(p.position), 0) from Person p where p.sheetId = :sheetId")
    long maxPosition(@org.springframework.data.repository.query.Param("sheetId") String sheetId);

    /** The position a person new to the sheet takes: the end of the list. */
    default long nextPosition(String sheetId) {
        return maxPosition(sheetId) + 1;
    }

    Optional<Person> findByIdAndSheetId(Long id, String sheetId);

    /** The person to save an edit to: every save bumps its version, even one that changes nothing. */
    @Lock(LockModeType.OPTIMISTIC_FORCE_INCREMENT)
    Optional<Person> findForUpdateByIdAndSheetId(Long id, String sheetId);

    /** The sheet's person with this name, ignoring case. */
    Optional<Person> findBySheetIdAndNameIgnoreCase(String sheetId, String name);

    /** The sheet's person with this alias, ignoring case. */
    @org.springframework.data.jpa.repository.Query("select p from Person p join p.aliases a"
            + " where p.sheetId = :sheetId and lower(a) = lower(:alias)")
    List<Person> findBySheetIdAndAlias(@org.springframework.data.repository.query.Param("sheetId") String sheetId,
            @org.springframework.data.repository.query.Param("alias") String alias);

    /** The sheet's person with this name or alias, ignoring case: the name first. */
    default Optional<Person> findBySheetIdAndNameOrAlias(String sheetId, String name) {
        Optional<Person> byName = findBySheetIdAndNameIgnoreCase(sheetId, name);
        return byName.isPresent() ? byName : findBySheetIdAndAlias(sheetId, name).stream().findFirst();
    }

    /** Whether another person on the sheet already has this name, ignoring case. */
    boolean existsBySheetIdAndNameIgnoreCaseAndIdNot(String sheetId, String name, Long id);

    /** Whether another person on the sheet already has this contact. */
    boolean existsBySheetIdAndContactAndIdNot(String sheetId, String contact, Long id);

    /** The people on any of these sheets. */
    List<Person> findBySheetIdIn(java.util.Collection<String> sheetIds);

    /** Put a person merged away back on the sheet under the id they had, at a position; the rest
     *  of them is restored on the entity this then loads. */
    @org.springframework.data.jpa.repository.Modifying(flushAutomatically = true, clearAutomatically = false)
    @org.springframework.data.jpa.repository.Query(value = "INSERT INTO person (id, sheet_id, name, grade, position, version)"
            + " VALUES (:id, :sheetId, :name, :grade, :position, 0)", nativeQuery = true)
    void reinsert(@org.springframework.data.repository.query.Param("id") Long id,
            @org.springframework.data.repository.query.Param("sheetId") String sheetId,
            @org.springframework.data.repository.query.Param("name") String name,
            @org.springframework.data.repository.query.Param("grade") String grade,
            @org.springframework.data.repository.query.Param("position") long position);
}
