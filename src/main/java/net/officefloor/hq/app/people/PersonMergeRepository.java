package net.officefloor.hq.app.people;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface PersonMergeRepository extends JpaRepository<PersonMerge, Long> {

    /** The last merge into the person on the sheet. */
    Optional<PersonMerge> findFirstBySheetIdAndIntoIdOrderByIdDesc(String sheetId, Long intoId);

    /** A merged person's name (they are kept off the list, so not found as a {@link Person}). */
    @Query(value = "select name from person where id = :id and sheet_id = :sheetId and merged_into is not null",
            nativeQuery = true)
    Optional<String> mergedName(Long id, String sheetId);

    /** Puts a merged person back on the list at a position, their name holding its place again. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = "update person set merged_into = null, name_key = :nameKey, position = :position"
            + " where id = :id and sheet_id = :sheetId", nativeQuery = true)
    int restore(Long id, String sheetId, String nameKey, long position);
}
