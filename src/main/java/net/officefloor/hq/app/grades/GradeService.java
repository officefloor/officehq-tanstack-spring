package net.officefloor.hq.app.grades;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * The sheet's grades (A, B and C, then those added to it in the order they were added) and which
 * of them are retired. Adding records GRADE_ADDED; a code that is not one to three capital
 * letters (400) or is already a grade of the sheet (409) is refused. Retiring records GRADE_RETIRED;
 * a grade that is not one of the sheet's (400) or is already retired (409) is refused. A retired
 * grade cannot be chosen for a new person or in an edit ({@link #requireChoosable}); people
 * already on it keep it.
 */
@Service
public class GradeService {

    /** The grades every sheet has. */
    public static final List<String> GRADES = List.of("A", "B", "C");

    /** A grade code: one to three capital letters. */
    private static final Pattern CODE = Pattern.compile("[A-Z]{1,3}");

    private final RetiredGradeRepository retired;
    private final AddedGradeRepository added;
    private final SheetService sheets;
    private final Audit audit;

    public GradeService(RetiredGradeRepository retired, AddedGradeRepository added, SheetService sheets,
            Audit audit) {
        this.retired = retired;
        this.added = added;
        this.sheets = sheets;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<GradeView> views(String sheetId) {
        Set<String> gone = retired.findBySheetId(sheetId).stream().map(RetiredGrade::getGrade)
                .collect(Collectors.toSet());
        return grades(sheetId).stream().map(g -> new GradeView(g, gone.contains(g))).toList();
    }

    /** The sheet's grades: A, B and C, then those added to it in the order they were added. */
    @Transactional(readOnly = true)
    public List<String> grades(String sheetId) {
        List<String> all = new ArrayList<>(GRADES);
        added.findBySheetIdOrderByIdAsc(sheetId).forEach(a -> all.add(a.getGrade()));
        return all;
    }

    /** Whether {@code grade} (stripped) is one of the sheet's grades. */
    @Transactional(readOnly = true)
    public boolean isGrade(String sheetId, String grade) {
        String g = grade == null ? "" : grade.strip();
        return GRADES.contains(g) || added.existsBySheetIdAndGrade(sheetId, g);
    }

    /** Refuses (400) a grade that is not one of the sheet's. */
    @Transactional(readOnly = true)
    public void requireGrade(String sheetId, String grade) {
        if (!isGrade(sheetId, grade)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "no such grade");
        }
    }

    /** Adds a grade to the sheet: one to three capital letters (400), not yet a grade (409). */
    @Transactional
    public void add(String sheetId, String user, String grade) {
        String g = grade == null ? "" : grade.strip();
        if (!CODE.matcher(g).matches()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a grade is one to three capital letters");
        }
        sheets.load(sheetId);
        // the sheet stays locked until this transaction ends, so two additions take turns
        sheets.lock(sheetId);
        if (isGrade(sheetId, g)) {
            throw alreadyAGrade();
        }
        try {
            added.saveAndFlush(new AddedGrade(sheetId, g));
        } catch (DataIntegrityViolationException raced) {
            throw alreadyAGrade();
        }
        audit.recordOnCommit("GRADE_ADDED sheet=" + sheetId + " by=" + user + " grade=" + g);
    }

    @Transactional
    public void retire(String sheetId, String user, String grade) {
        String g = grade == null ? "" : grade.strip();
        if (!isGrade(sheetId, g)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "no such grade");
        }
        sheets.load(sheetId);
        // the sheet stays locked until this transaction ends, so two retirements take turns
        sheets.lock(sheetId);
        if (retired.existsBySheetIdAndGrade(sheetId, g)) {
            throw alreadyRetired();
        }
        try {
            retired.saveAndFlush(new RetiredGrade(sheetId, g));
        } catch (DataIntegrityViolationException raced) {
            throw alreadyRetired();
        }
        audit.recordOnCommit("GRADE_RETIRED sheet=" + sheetId + " by=" + user + " grade=" + g);
    }

    @Transactional(readOnly = true)
    public boolean isRetired(String sheetId, String grade) {
        return grade != null && retired.existsBySheetIdAndGrade(sheetId, grade.strip());
    }

    /** Refuses choosing a grade that is not one of the sheet's (400) or is retired (409). */
    @Transactional(readOnly = true)
    public void requireChoosable(String sheetId, String grade) {
        requireGrade(sheetId, grade);
        if (isRetired(sheetId, grade)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "grade " + grade.strip() + " is retired");
        }
    }

    /** The grade a new person takes when none is given: the sheet's default grade, or A when that is retired. */
    @Transactional(readOnly = true)
    public String defaultGrade(String sheetId, String setDefault) {
        return !isGrade(sheetId, setDefault) || isRetired(sheetId, setDefault) ? "A" : setDefault;
    }

    private static ResponseStatusException alreadyAGrade() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "already a grade");
    }

    private static ResponseStatusException alreadyRetired() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "grade already retired");
    }
}
