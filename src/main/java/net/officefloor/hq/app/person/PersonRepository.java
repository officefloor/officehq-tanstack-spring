package net.officefloor.hq.app.person;

import java.util.List;
import java.util.Optional;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface PersonRepository extends JpaRepository<Person, Long> {

    /** The sheet's people in the order they were added. */
    List<Person> findBySheetIdOrderByIdAsc(String sheetId);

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
