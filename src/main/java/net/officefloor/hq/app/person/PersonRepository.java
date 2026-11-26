package net.officefloor.hq.app.person;

import java.util.List;
import java.util.Optional;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PersonRepository extends JpaRepository<Person, Long> {

    /** The sheet's people in list order: by their position, then in the order they were added. */
    List<Person> findBySheetIdOrderByPositionAscIdAsc(String sheetId);

    /** The highest position held on the sheet (0 when it has no one). */
    @Query("SELECT COALESCE(MAX(p.position), 0) FROM Person p WHERE p.sheetId = :sheetId")
    long maxPosition(@Param("sheetId") String sheetId);

    /** Set the person's position without raising their version (a move is not an edit of the person). */
    @org.springframework.data.jpa.repository.Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE Person p SET p.position = :position WHERE p.id = :id")
    int setPosition(@Param("id") Long id, @Param("position") long position);

    Optional<Person> findByIdAndSheetId(Long id, String sheetId);

    /** The person, locked until the transaction ends (without raising their version), so two statements run one after the other. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Person p WHERE p.id = :id AND p.sheetId = :sheetId")
    Optional<Person> lockByIdAndSheetId(@Param("id") Long id, @Param("sheetId") String sheetId);

    /** The sheet's people whose name matches, without regard to case (names are stored trimmed). */
    List<Person> findBySheetIdAndNameIgnoreCase(String sheetId, String name);

    /** The sheet's people with this contact (contacts are stored trimmed and lower-cased). */
    List<Person> findBySheetIdAndContact(String sheetId, String contact);

    /** The sheet's people with an alias that matches, without regard to case (aliases are stored trimmed). */
    @Query("SELECT DISTINCT p FROM Person p JOIN p.aliases a WHERE p.sheetId = :sheetId AND LOWER(a) = LOWER(:alias)")
    List<Person> findBySheetIdAndAliasIgnoreCase(@Param("sheetId") String sheetId, @Param("alias") String alias);
}
