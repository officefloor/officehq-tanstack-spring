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

/** The sheet's grades — A, B and C, then those added, in the order added — and which of them are
 *  retired. A retired grade cannot be chosen for a person
 *  (added, or given in an edit); people already on it keep it. */
@Service
public class GradeService {

    /** A grade and whether it is retired on the sheet. */
    public record GradeState(String grade, boolean retired) {}

    /** The code of an added grade: one to three capital letters. */
    public static final String CODE = "[A-Z]{1,3}";

    private final RetiredGradeRepository retired;
    private final AddedGradeRepository added;
    private final SheetService sheets;
    private final Audit audit;

    public GradeService(RetiredGradeRepository retired, AddedGradeRepository added, SheetService sheets, Audit audit) {
        this.retired = retired;
        this.added = added;
        this.sheets = sheets;
        this.audit = audit;
    }

    @Transactional
    public List<GradeState> list(String sheetId, String user) {
        sheets.load(sheetId, user);
        Set<String> gone = retiredGrades(sheetId);
        return grades(sheetId).stream().map(g -> new GradeState(g, gone.contains(g))).toList();
    }

    /** The sheet's grades: A, B and C, then those added, in the order added. */
    @Transactional(readOnly = true)
    public List<String> grades(String sheetId) {
        List<String> all = new java.util.ArrayList<>(Sheet.GRADES);
        added.findBySheetIdOrderByIdAsc(sheetId).forEach(g -> all.add(g.getGrade()));
        return all;
    }

    /** Whether the grade is one of the sheet's grades. */
    public boolean isGrade(String sheetId, String grade) {
        return grade != null && (Sheet.GRADES.contains(grade) || added.existsBySheetIdAndGrade(sheetId, grade));
    }

    /** Refuses (400) a grade that is not one of the sheet's grades. */
    public void requireGrade(String sheetId, String grade) {
        if (!isGrade(sheetId, grade)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "no such grade");
        }
    }

    /** Adds a grade (blanks around it ignored); refused when it is not one to three capital letters
     *  (400) or already a grade of the sheet (409). */
    @Transactional
    public GradeState add(String sheetId, String user, String code) {
        String grade = code == null ? "" : code.strip();
        if (!grade.matches(CODE)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a grade is one to three capital letters");
        }
        sheets.lock(sheetId, user);
        if (isGrade(sheetId, grade)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "already a grade");
        }
        try {
            added.saveAndFlush(new AddedGrade(sheetId, grade));
        } catch (DataIntegrityViolationException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "grade added meanwhile");
        }
        audit.recordChange("GRADE_ADDED sheet=" + sheetId + " by=" + user + " grade=" + grade);
        return new GradeState(grade, false);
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

    /** Refuses a grade that is not one of the sheet's (400) or is retired on it (409). */
    public void requireNotRetired(String sheetId, String grade) {
        requireGrade(sheetId, grade);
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
        requireGrade(sheetId, grade);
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
