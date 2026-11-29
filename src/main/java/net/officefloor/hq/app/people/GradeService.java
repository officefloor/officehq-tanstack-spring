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
    private final SheetService sheets;
    private final ApplicationEventPublisher events;
    private final PersonService people;
    private final SettingService settings;
    private final Rollup rollup;

    public GradeService(GradeRetiredRepository retired, SheetService sheets, ApplicationEventPublisher events,
                        PersonService people, SettingService settings, Rollup rollup) {
        this.rollup = rollup;
        this.retired = retired;
        this.sheets = sheets;
        this.events = events;
        this.people = people;
        this.settings = settings;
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
        if (retired.existsBySheetIdAndGrade(sheetId, grade)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "that grade is already retired");
        }
        GradeRetired saved = retired.saveAndFlush(new GradeRetired(sheetId, grade));
        events.publishEvent(GradeChanged.retired(user, saved));
        return saved;
    }

    /** Merge grade {@code from} into {@code into}: every person whose grade in force on the sheet's today is
     *  {@code from} is given {@code into} from the sheet's today, each in list order exactly as saving them through
     *  the person form would, in one transaction: a refusal for any one writes nothing; then the rollup lines of the merge as a whole. Refused (403, nothing written)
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
        Rollup.Snapshot before = rollup.snapshot(sheetId);
        events.publishEvent(GradeChanged.merged(sheetId, user, from, into));
        LocalDate today = sheets.today(sheetId);
        java.util.List<Long> ids = people.list(sheetId).stream()
                .filter(p -> p.gradeOn(today) == from).map(Person::getId).toList();
        int changed = people.bulkGrade(sheetId, user, ids, into, null);
        // the merge as a whole: the rollup lines of everything it changed
        rollup.audit(sheetId, user, before);
        return changed;
    }
}
