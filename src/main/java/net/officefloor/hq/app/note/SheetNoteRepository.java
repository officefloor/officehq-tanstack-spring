package net.officefloor.hq.app.note;

import java.time.LocalDate;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SheetNoteRepository extends JpaRepository<SheetNote, Long> {

    /** The sheet's notes, newest first. */
    List<SheetNote> findBySheetIdOrderByIdDesc(String sheetId);

    /**
     * The sheet's notes added while its today was on or before the date, newest first, read from the
     * stored sheet (not an as-of view's kept copy), so every note added by then is found.
     */
    @Query(nativeQuery = true, value = "SELECT * FROM PUBLIC.sheet_note WHERE sheet_id = :sheet AND added_on <= :asOf ORDER BY id DESC")
    List<SheetNote> findAddedOnOrBefore(@Param("sheet") String sheet, @Param("asOf") LocalDate asOf);
}
