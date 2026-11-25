package net.officefloor.hq.app.grade;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** The sheet's grades and which of them are retired. A retired grade cannot be chosen for a person
 *  (added, or given in an edit); people already on it keep it. */
@Service
public class GradeService {

    /** A grade and whether it is retired on the sheet. */
    public record GradeState(String grade, boolean retired) {}

    private final RetiredGradeRepository retired;
    private final SheetService sheets;
    private final Audit audit;

    public GradeService(RetiredGradeRepository retired, SheetService sheets, Audit audit) {
        this.retired = retired;
        this.sheets = sheets;
        this.audit = audit;
    }

    @Transactional
    public List<GradeState> list(String sheetId, String user) {
        sheets.load(sheetId, user);
        Set<String> gone = retiredGrades(sheetId);
        return Sheet.GRADES.stream().map(g -> new GradeState(g, gone.contains(g))).toList();
    }

    /** The sheet's retired grades. */
    @Transactional(readOnly = true)
    public Set<String> retiredGrades(String sheetId) {
        return retired.findBySheetIdOrderByIdAsc(sheetId).stream().map(RetiredGrade::getGrade)
                .collect(Collectors.toSet());
    }

    public boolean isRetired(String sheetId, String grade) {
        return grade != null && retired.existsBySheetIdAndGrade(sheetId, grade);
    }

    /** Refuses (409) a grade retired on the sheet. */
    public void requireNotRetired(String sheetId, String grade) {
        if (isRetired(sheetId, grade)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "grade " + grade + " is retired");
        }
    }

    /** The grade a new person takes when none is given: the sheet's default grade, or A when that is
     *  blank or retired. */
    public String defaultGrade(String sheetId, Sheet sheet) {
        String g = sheet.getDefaultGrade();
        return isRetired(sheetId, g) ? "A" : g;
    }

    /** Retires a grade; refused when it is not one of the grades (400) or already retired (409). */
    @Transactional
    public GradeState retire(String sheetId, String user, String grade) {
        sheets.lock(sheetId, user);
        if (grade == null || !Sheet.GRADES.contains(grade)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "no such grade");
        }
        if (retired.existsBySheetIdAndGrade(sheetId, grade)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "grade already retired");
        }
        try {
            retired.saveAndFlush(new RetiredGrade(sheetId, grade));
        } catch (DataIntegrityViolationException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "grade retired meanwhile");
        }
        audit.recordChange("GRADE_RETIRED sheet=" + sheetId + " by=" + user + " grade=" + grade);
        return new GradeState(grade, true);
    }
}
