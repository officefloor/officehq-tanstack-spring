package net.officefloor.hq.app.grade;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.person.Grade;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The sheet's grades and which of them are retired. A retired grade may no longer be chosen for a
 * person (added, edited, imported or quick-added); people already on it keep it.
 */
@Service
public class GradeService {

    /** A grade and whether it is retired on the sheet. */
    public record GradeState(Grade grade, boolean retired) {
    }

    private final RetiredGradeRepository retired;
    private final SheetGradeRepository added;
    private final GradeCatalog catalog;
    private final SheetService sheets;
    private final Audit audit;

    public GradeService(RetiredGradeRepository retired, SheetGradeRepository added, GradeCatalog catalog,
            SheetService sheets, Audit audit) {
        this.retired = retired;
        this.added = added;
        this.catalog = catalog;
        this.sheets = sheets;
        this.audit = audit;
    }

    /** Every grade, in order, with whether it is retired on the sheet. */
    @Transactional(readOnly = true)
    public List<GradeState> list(String sheet) {
        sheets.today(sheet); // refuses an unknown sheet
        Set<Grade> off = retiredOn(sheet);
        return catalog.of(sheet).stream().map(g -> new GradeState(g, off.contains(g))).toList();
    }

    /** The grades retired on the sheet. */
    @Transactional(readOnly = true)
    public Set<Grade> retiredOn(String sheet) {
        Set<Grade> off = new HashSet<>();
        retired.findBySheetId(sheet).forEach(r -> off.add(r.getGrade()));
        return off;
    }

    /** Retires a grade on the sheet, writing GRADE_RETIRED; a grade already retired is refused. */
    @Transactional
    public void retire(String sheet, String user, Grade grade) {
        sheets.today(sheet); // refuses an unknown sheet
        catalog.require(sheet, grade);
        if (retired.existsBySheetIdAndGrade(sheet, grade)) {
            throw new GradeRetiredException(sheet, grade);
        }
        retired.saveAndFlush(new RetiredGrade(sheet, grade));
        audit.recordOnCommit("GRADE_RETIRED sheet=" + sheet + " by=" + user.strip() + " grade=" + grade);
    }

    /**
     * Adds a grade to the sheet, writing GRADE_ADDED; the code (its surrounding spaces ignored)
     * must be one to three capital letters and not yet a grade of the sheet.
     */
    @Transactional
    public Grade add(String sheet, String user, String code) {
        sheets.today(sheet); // refuses an unknown sheet
        sheets.requireNotArchived(sheet);
        String c = code == null ? "" : code.strip();
        if (!Grade.isCode(c)) {
            throw new GradeAddRefusedException("A grade is one to three capital letters");
        }
        Grade grade = Grade.valueOf(c);
        if (catalog.has(sheet, grade)) {
            throw new GradeAddRefusedException("Grade " + grade + " is already a grade");
        }
        added.saveAndFlush(new SheetGrade(sheet, grade));
        audit.recordOnCommit("GRADE_ADDED sheet=" + sheet + " by=" + user.strip() + " grade=" + grade);
        return grade;
    }
}
