package net.officefloor.hq.app.grades;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * The sheet's grades (A, B and C) and which of them are retired. Retiring records GRADE_RETIRED;
 * a grade that is not one of the sheet's (400) or is already retired (409) is refused. A retired
 * grade cannot be chosen for a new person or in an edit ({@link #requireChoosable}); people
 * already on it keep it.
 */
@Service
public class GradeService {

    /** The grades every sheet has. */
    public static final List<String> GRADES = List.of("A", "B", "C");

    private final RetiredGradeRepository retired;
    private final SheetService sheets;
    private final Audit audit;

    public GradeService(RetiredGradeRepository retired, SheetService sheets, Audit audit) {
        this.retired = retired;
        this.sheets = sheets;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<GradeView> views(String sheetId) {
        Set<String> gone = retired.findBySheetId(sheetId).stream().map(RetiredGrade::getGrade)
                .collect(Collectors.toSet());
        return GRADES.stream().map(g -> new GradeView(g, gone.contains(g))).toList();
    }

    @Transactional
    public void retire(String sheetId, String user, String grade) {
        String g = grade == null ? "" : grade.strip();
        if (!GRADES.contains(g)) {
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

    /** Refuses (409) choosing a retired grade. */
    @Transactional(readOnly = true)
    public void requireChoosable(String sheetId, String grade) {
        if (isRetired(sheetId, grade)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "grade " + grade.strip() + " is retired");
        }
    }

    /** The grade a new person takes when none is given: the sheet's default grade, or A when that is retired. */
    @Transactional(readOnly = true)
    public String defaultGrade(String sheetId, String setDefault) {
        return isRetired(sheetId, setDefault) ? "A" : setDefault;
    }

    private static ResponseStatusException alreadyRetired() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "grade already retired");
    }
}
