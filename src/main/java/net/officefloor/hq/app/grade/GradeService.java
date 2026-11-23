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

/** The grades a person can hold on each sheet, and their retirement. */
@Service
public class GradeService {

    /** The grades a person can hold. */
    public static final List<String> GRADES = List.of("A", "B", "C");

    private final SheetService sheets;
    private final SheetRepository sheetRepository;
    private final Audit audit;

    public GradeService(SheetService sheets, SheetRepository sheetRepository, Audit audit) {
        this.sheets = sheets;
        this.sheetRepository = sheetRepository;
        this.audit = audit;
    }

    /** The grades retired on the sheet, in the order retired. */
    @Transactional(readOnly = true)
    public List<String> retired(String sheetId) {
        return sheetRepository.findById(sheetId).map(Sheet::retiredGradeList).orElse(List.of());
    }

    /** Retire a grade: GRADE_RETIRED. People on it keep it, but it can no longer be chosen. Anything
     *  not a grade, or a grade already retired, is refused. */
    @Transactional
    public Sheet retire(String sheetId, String user, String grade) {
        String value = grade == null ? "" : grade.trim();
        if (!GRADES.contains(value)) {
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
