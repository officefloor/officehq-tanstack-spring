package net.officefloor.hq.app.people;

import java.util.Set;
import java.util.stream.Collectors;
import java.time.LocalDate;
import net.officefloor.hq.app.rollup.Rollup;
import net.officefloor.hq.app.settings.Role;
import net.officefloor.hq.app.settings.SettingService;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** The sheet's grades and which of them are retired. */
@Service
public class GradeService {

    private final GradeRetiredRepository retired;
    private final SheetGradeRepository added;
    private final SheetService sheets;
    private final ApplicationEventPublisher events;
    private final PersonService people;
    private final SettingService settings;
    private final Rollup rollup;

    public GradeService(GradeRetiredRepository retired, SheetGradeRepository added, SheetService sheets, ApplicationEventPublisher events,
                        PersonService people, SettingService settings, Rollup rollup) {
        this.rollup = rollup;
        this.retired = retired;
        this.added = added;
        this.sheets = sheets;
        this.events = events;
        this.people = people;
        this.settings = settings;
    }

    /** The sheet's grades: the standard ones (A, B and C), then those the sheet added, in the order added. */
    @Transactional(readOnly = true)
    public java.util.List<Grade> grades(String sheetId) {
        return gradesOf(added, sheetId);
    }

    /** The sheet's grades, read through {@code added}: the standard ones, then those the sheet added. */
    public static java.util.List<Grade> gradesOf(SheetGradeRepository added, String sheetId) {
        java.util.List<Grade> all = new java.util.ArrayList<>(Grade.values());
        for (SheetGrade g : added.findBySheetIdOrderById(sheetId)) {
            if (!all.contains(g.getGrade())) all.add(g.getGrade());
        }
        return all;
    }

    /** Whether {@code grade} is one of the sheet's grades. */
    public static boolean isGradeOf(SheetGradeRepository added, String sheetId, Grade grade) {
        return grade != null && (grade.isStandard() || added.existsBySheetIdAndGrade(sheetId, grade));
    }

    /** Refused (422, nothing written) unless {@code grade} is one of the sheet's grades. */
    @Transactional(readOnly = true)
    public void requireGrade(String sheetId, Grade grade) {
        if (!isGradeOf(added, sheetId, grade)) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "no such grade on the sheet");
        }
    }

    /** Add a grade to the sheet: {@code code}, trimmed, is one to three capital letters (400 otherwise) and not yet one
     *  of the sheet's grades (409 otherwise); refused, nothing is written. */
    @Transactional
    public Grade add(String sheetId, String user, String code) {
        String trimmed = code == null ? "" : code.trim();
        if (!trimmed.matches(Grade.CODE)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a grade is one to three capital letters");
        }
        Grade grade = Grade.valueOf(trimmed);
        sheets.load(sheetId, user);
        sheets.lock(sheetId);
        if (isGradeOf(added, sheetId, grade)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "that grade already exists");
        }
        added.saveAndFlush(new SheetGrade(sheetId, grade));
        events.publishEvent(GradeChanged.added(sheetId, user, grade));
        return grade;
    }

    /** The sheet's retired grades. */
    @Transactional(readOnly = true)
    public Set<Grade> retired(String sheetId) {
        return retired.findBySheetId(sheetId).stream().map(GradeRetired::getGrade).collect(Collectors.toSet());
    }

    /** Retire a grade; refused (409, nothing written) when it is already retired. */
    @Transactional
    public GradeRetired retire(String sheetId, String user, Grade grade) {
        sheets.load(sheetId, user);
        sheets.lock(sheetId);
        requireGrade(sheetId, grade);
        if (retired.existsBySheetIdAndGrade(sheetId, grade)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "that grade is already retired");
        }
        GradeRetired saved = retired.saveAndFlush(new GradeRetired(sheetId, grade));
        events.publishEvent(GradeChanged.retired(user, saved));
        return saved;
    }

    /** Merge grade {@code from} into {@code into}: every person whose grade in force on the sheet's today is
     *  {@code from} is given {@code into} from the sheet's today, each in list order exactly as saving them through
     *  the person form would, in one transaction: a refusal for any one writes nothing; then, retroactively, every grade record of theirs on {@code from} becomes {@code into}; then the rollup lines of the merge as a whole. Refused (403, nothing written)
     *  when the user is not a steward; (409) for the same grade twice. How many people were changed. */
    @Transactional
    public int merge(String sheetId, String user, Grade from, Grade into) {
        sheets.load(sheetId, user);
        if (settings.roleOf(sheetId, user) != Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "only a steward merges grades");
        }
        if (from == into) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a grade cannot be merged into itself");
        }
        sheets.lock(sheetId);
        requireGrade(sheetId, from);
        requireGrade(sheetId, into);
        Rollup.Snapshot before = rollup.snapshot(sheetId);
        events.publishEvent(GradeChanged.merged(sheetId, user, from, into));
        LocalDate today = sheets.today(sheetId);
        java.util.List<Long> ids = people.list(sheetId).stream()
                .filter(p -> p.gradeOn(today) == from).map(Person::getId).toList();
        int changed = people.bulkGrade(sheetId, user, ids, into, null);
        // retroactive: every grade record of each person moved on the merged grade becomes the other grade
        people.regrade(sheetId, ids, from, into);
        // the merge as a whole: the rollup lines of everything it changed
        rollup.audit(sheetId, user, before);
        return changed;
    }
}
