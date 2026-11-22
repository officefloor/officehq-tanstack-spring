package net.officefloor.hq.app.person;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PersonRepository extends JpaRepository<Person, Long> {

    /** The sheet's people in list order: by position, then in the order they were added. */
    List<Person> findBySheetIdOrderByPositionAscIdAsc(String sheetId);

    /** The highest position on the sheet; null when it has no people. */
    @Query("select max(p.position) from Person p where p.sheetId = :sheetId")
    Integer maxPosition(@Param("sheetId") String sheetId);

    /** The person on the sheet holding this name key, if any. */
    Optional<Person> findBySheetIdAndNameKey(String sheetId, String nameKey);

    /** The person on the sheet holding this contact, if any. */
    Optional<Person> findBySheetIdAndContact(String sheetId, String contact);

    Optional<Person> findByIdAndSheetId(Long id, String sheetId);

    /** A person on the sheet hidden by a merge into another, if any. */
    @Query(value = "select * from person where id = :id and sheet_id = :sheetId and merged_into is not null",
            nativeQuery = true)
    Optional<Person> findMergedByIdAndSheetId(@Param("id") Long id, @Param("sheetId") String sheetId);
}
