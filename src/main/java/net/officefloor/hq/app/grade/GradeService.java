package net.officefloor.hq.app.grade;

import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** The grades a person can hold on each sheet: A, B and C, then those added; and their retirement. */
@Service
public class GradeService {

    /** The code of a grade that can be added: one to three capital letters. */
    private static final String CODE = "[A-Z]{1,3}";

    private final SheetService sheets;
    private final SheetRepository sheetRepository;
    private final Audit audit;

    public GradeService(SheetService sheets, SheetRepository sheetRepository, Audit audit) {
        this.sheets = sheets;
        this.sheetRepository = sheetRepository;
        this.audit = audit;
    }

    /** Every grade on the sheet, in order. */
    @Transactional(readOnly = true)
    public List<String> grades(String sheetId) {
        return sheets.grades(sheetId);
    }

    /** The grades retired on the sheet, in the order retired. */
    @Transactional(readOnly = true)
    public List<String> retired(String sheetId) {
        return sheetRepository.findById(sheetId).map(Sheet::retiredGradeList).orElse(List.of());
    }

    /** Add a grade: GRADE_ADDED. A code (trimmed) of one to three capital letters not yet a grade on
     *  the sheet; anything else is refused. */
    @Transactional
    public Sheet add(String sheetId, String user, String grade) {
        String value = grade == null ? "" : grade.trim();
        if (!value.matches(CODE)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A grade is one to three capital letters");
        }
        Sheet sheet = sheets.lock(sheetId, user);
        if (sheet.isGrade(value)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Grade " + value + " is already a grade");
        }
        sheet.addGrade(value);
        Sheet saved = sheetRepository.saveAndFlush(sheet);
        audit.recordOnCommit("GRADE_ADDED sheet=" + sheetId + " by=" + user + " grade=" + value);
        return saved;
    }

    /** Retire a grade: GRADE_RETIRED. People on it keep it, but it can no longer be chosen. Anything
     *  not a grade, or a grade already retired, is refused. */
    @Transactional
    public Sheet retire(String sheetId, String user, String grade) {
        String value = grade == null ? "" : grade.trim();
        if (!sheets.isGrade(sheetId, value)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Not a grade: " + value);
        }
        Sheet sheet = sheets.lock(sheetId, user);
        if (sheet.isGradeRetired(value)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Grade " + value + " is already retired");
        }
        sheet.retireGrade(value);
        Sheet saved = sheetRepository.saveAndFlush(sheet);
        audit.recordOnCommit("GRADE_RETIRED sheet=" + sheetId + " by=" + user + " grade=" + value);
        return saved;
    }
}
