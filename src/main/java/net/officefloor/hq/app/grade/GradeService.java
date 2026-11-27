package net.officefloor.hq.app.grade;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import net.officefloor.hq.app.AuditEvent;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * The sheet's grades (A, B and C, then those added to the sheet, in the order added) and which of them
 * are retired. A retired grade stays with the people
 * who have it, but cannot be chosen for a person again.
 */
@Service
public class GradeService {

    /** The grades every sheet has. */
    public static final List<String> GRADES = List.of("A", "B", "C");

    /** The grade a person falls back on when the sheet's default grade is retired. */
    public static final String FALLBACK = "A";

    /** The form of a grade's code: one to three capital letters. */
    public static final String CODE = "[A-Z]{1,3}";

    private final RetiredGradeRepository retired;
    private final SheetGradeRepository added;
    private final SheetService sheets;
    private final EntityManager entityManager;
    private final ApplicationEventPublisher events;

    public GradeService(RetiredGradeRepository retired, SheetGradeRepository added, SheetService sheets,
            EntityManager entityManager, ApplicationEventPublisher events) {
        this.retired = retired;
        this.added = added;
        this.sheets = sheets;
        this.entityManager = entityManager;
        this.events = events;
    }

    /** The sheet's grades, in order: A, B and C, then those added, in the order added. */
    @Transactional(readOnly = true)
    public List<String> grades(String sheetId) {
        List<String> all = new ArrayList<>(GRADES);
        added.findBySheetIdOrderByIdAsc(sheetId).forEach(g -> all.add(g.getGrade()));
        return all;
    }

    /** Whether the code is one of the sheet's grades. */
    @Transactional(readOnly = true)
    public boolean isGrade(String sheetId, String grade) {
        return grade != null && (GRADES.contains(grade) || added.existsBySheetIdAndGrade(sheetId, grade));
    }

    /** Refuse a code that is not one of the sheet's grades. */
    @Transactional(readOnly = true)
    public void requireGrade(String sheetId, String grade) {
        if (!isGrade(sheetId, grade)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No such grade");
        }
    }

    /**
     * Add a grade to the sheet (trimmed); one not one to three capital letters, or already a grade, is
     * refused. Writes GRADE_ADDED.
     */
    @Transactional
    public void add(String sheetId, String grade, String user) {
        String g = grade == null ? "" : grade.strip();
        if (!g.matches(CODE)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A grade is one to three capital letters");
        }
        // Lock the sheet so the same grade added twice at once cannot both pass the check.
        Sheet sheet = sheets.get(sheetId);
        entityManager.lock(sheet, LockModeType.PESSIMISTIC_WRITE);
        if (isGrade(sheetId, g)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The grade " + g + " already exists");
        }
        added.saveAndFlush(new SheetGrade(sheetId, g));
        events.publishEvent(new AuditEvent("GRADE_ADDED", sheetId, user.strip(), "grade=" + g));
    }

    /** The sheet's retired grades. */
    @Transactional(readOnly = true)
    public Set<String> retired(String sheetId) {
        sheets.get(sheetId);
        return retired.findBySheetId(sheetId).stream().map(RetiredGrade::getGrade).collect(Collectors.toSet());
    }

    @Transactional(readOnly = true)
    public boolean isRetired(String sheetId, String grade) {
        return retired.existsBySheetIdAndGrade(sheetId, grade);
    }

    /** Refuse a grade chosen for a person when it is not one of the sheet's grades, or is retired on it. */
    @Transactional(readOnly = true)
    public void requireChoosable(String sheetId, String grade) {
        requireGrade(sheetId, grade);
        if (isRetired(sheetId, grade)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The grade " + grade + " is retired");
        }
    }

    /** The sheet's default grade (none set: A); a retired one falls back to A. */
    @Transactional(readOnly = true)
    public String defaultGrade(String sheetId) {
        String grade = sheets.get(sheetId).defaultGradeOrA();
        return isRetired(sheetId, grade) ? FALLBACK : grade;
    }

    /** Retire a grade on the sheet; one not a grade, or already retired, is refused. Writes GRADE_RETIRED. */
    @Transactional
    public void retire(String sheetId, String grade, String user) {
        String g = grade == null ? "" : grade.strip();
        requireGrade(sheetId, g);
        // Lock the sheet so the same grade retired twice at once cannot both pass the check.
        Sheet sheet = sheets.get(sheetId);
        entityManager.lock(sheet, LockModeType.PESSIMISTIC_WRITE);
        if (retired.existsBySheetIdAndGrade(sheetId, g)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The grade " + g + " is already retired");
        }
        retired.saveAndFlush(new RetiredGrade(sheetId, g));
        events.publishEvent(new AuditEvent("GRADE_RETIRED", sheetId, user.strip(), "grade=" + g));
    }
}
