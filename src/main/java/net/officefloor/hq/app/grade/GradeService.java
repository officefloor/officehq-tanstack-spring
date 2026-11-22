package net.officefloor.hq.app.grade;

import java.util.Arrays;
import java.util.EnumSet;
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
    private final SheetService sheets;
    private final Audit audit;

    public GradeService(RetiredGradeRepository retired, SheetService sheets, Audit audit) {
        this.retired = retired;
        this.sheets = sheets;
        this.audit = audit;
    }

    /** Every grade, in order, with whether it is retired on the sheet. */
    @Transactional(readOnly = true)
    public List<GradeState> list(String sheet) {
        sheets.today(sheet); // refuses an unknown sheet
        Set<Grade> off = retiredOn(sheet);
        return Arrays.stream(Grade.values()).map(g -> new GradeState(g, off.contains(g))).toList();
    }

    /** The grades retired on the sheet. */
    @Transactional(readOnly = true)
    public Set<Grade> retiredOn(String sheet) {
        Set<Grade> off = EnumSet.noneOf(Grade.class);
        retired.findBySheetId(sheet).forEach(r -> off.add(r.getGrade()));
        return off;
    }

    /** Retires a grade on the sheet, writing GRADE_RETIRED; a grade already retired is refused. */
    @Transactional
    public void retire(String sheet, String user, Grade grade) {
        sheets.today(sheet); // refuses an unknown sheet
        if (retired.existsBySheetIdAndGrade(sheet, grade)) {
            throw new GradeRetiredException(sheet, grade);
        }
        retired.saveAndFlush(new RetiredGrade(sheet, grade));
        audit.recordOnCommit("GRADE_RETIRED sheet=" + sheet + " by=" + user.strip() + " grade=" + grade);
    }
}
