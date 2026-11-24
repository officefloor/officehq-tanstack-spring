package net.officefloor.hq.app.person;

import java.util.List;
import java.util.Optional;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface PersonRepository extends JpaRepository<Person, Long> {

    /** The sheet's people in list order: by position (a new person goes to the end), then by id. */
    List<Person> findBySheetIdOrderByPositionAscIdAsc(String sheetId);

    /** The highest position on the sheet; 0 when it has no one. */
    @Query("select coalesce(max(p.position), 0) from Person p where p.sheetId = ?1")
    int maxPosition(String sheetId);

    /** Sets a person's place in the list without raising their version (a move is not an edit). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update Person p set p.position = ?2 where p.id = ?1")
    int setPosition(Long id, int position);

    Optional<Person> findByIdAndSheetId(Long id, String sheetId);

    /** The person, locked until the transaction ends (without raising their version). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Person p where p.id = ?1 and p.sheetId = ?2")
    Optional<Person> findForUpdate(Long id, String sheetId);

    /** Whether a person on the sheet already has this (trimmed) name, ignoring case. */
    boolean existsBySheetIdAndNameIgnoreCase(String sheetId, String name);

    /** The person on the sheet with this (trimmed) name, ignoring case. */
    Optional<Person> findFirstBySheetIdAndNameIgnoreCase(String sheetId, String name);

    /** As above, but not counting the person with this id (the one being edited). */
    boolean existsBySheetIdAndNameIgnoreCaseAndIdNot(String sheetId, String name, Long id);

    /** Whether a person on any of these sheets has this (trimmed) name, ignoring case. */
    boolean existsBySheetIdInAndNameIgnoreCase(java.util.Collection<String> sheetIds, String name);

    /** The people on any of these sheets. */
    List<Person> findBySheetIdIn(java.util.Collection<String> sheetIds);

    /** Whether a person on the sheet already has this contact. */
    boolean existsBySheetIdAndContact(String sheetId, String contact);

    /** As above, but not counting the person with this id (the one being edited). */
    boolean existsBySheetIdAndContactAndIdNot(String sheetId, String contact, Long id);
}
