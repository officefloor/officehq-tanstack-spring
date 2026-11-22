package net.officefloor.hq.app.grade;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

/**
 * A sheet's added grades. They are not dated (see the as-of view), so the grades of a sheet are
 * always read from the stored sheet, even while an as-of view points the session elsewhere.
 */
public interface SheetGradeRepository extends JpaRepository<SheetGrade, Long> {

    /** The codes of the grades the sheet added, in the order added, as the store holds them now. */
    @Query(value = "SELECT grade FROM PUBLIC.sheet_grade WHERE sheet_id = ?1 ORDER BY id", nativeQuery = true)
    List<String> codesAdded(String sheetId);

    List<SheetGrade> findBySheetIdOrderByIdAsc(String sheetId);
}
