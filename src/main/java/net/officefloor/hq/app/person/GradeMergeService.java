package net.officefloor.hq.app.person;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.util.List;
import net.officefloor.hq.app.AuditEvent;
import net.officefloor.hq.app.access.AccessService;
import net.officefloor.hq.app.grade.GradeService;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Merges one grade into another: every person whose grade in force on the sheet's today is the merged
 * grade is given the other from the sheet's today, in list order, each exactly as saving the person form
 * would ({@link PersonService#regrade}: PERSON_EDITED and the rollup lines), and the merge as a whole is
 * followed by the rollup lines of the figures it moved. The merge is retroactive: every grade record of each
 * person moved that is on the merged grade then becomes the other grade, whatever its date. Only a steward may merge; the
 * same grade twice, or a grade that is not one, is refused. All in one transaction: a refusal changes
 * nothing. Writes GRADE_MERGED before the people's lines.
 */
@Service
public class GradeMergeService {

    private final PersonService service;
    private final AccessService access;
    private final SheetService sheets;
    private final EntityManager entityManager;
    private final ApplicationEventPublisher events;
    private final RollupService rollup;
    private final GradeService grades;

    public GradeMergeService(PersonService service, AccessService access, SheetService sheets,
            EntityManager entityManager, ApplicationEventPublisher events, RollupService rollup, GradeService grades) {
        this.grades = grades;
        this.rollup = rollup;
        this.service = service;
        this.access = access;
        this.sheets = sheets;
        this.entityManager = entityManager;
        this.events = events;
    }

    /** The number of people given the other grade. */
    @Transactional
    public int merge(String sheetId, String from, String into, String user) {
        String f = from == null ? "" : from.strip();
        String t = into == null ? "" : into.strip();
        if (!grades.isGrade(sheetId, f) || !grades.isGrade(sheetId, t)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No such grade");
        }
        if (f.equals(t)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A grade cannot be merged into itself");
        }
        access.requireEditor(sheetId, user);
        access.requireSteward(sheetId, user, "Only a steward can merge grades");
        // Lock the sheet so two merges (or a merge and a person save) on it are taken one after the other.
        entityManager.lock(sheets.get(sheetId), LockModeType.PESSIMISTIC_WRITE);
        // The merge as a whole is followed by the rollup lines of whatever figures it moved, after each
        // person's own lines.
        return rollup.tracking(sheetId, user, () -> {
            events.publishEvent(new AuditEvent("GRADE_MERGED", sheetId, user.strip(), "from=" + f, "into=" + t));
            LocalDate today = sheets.today(sheetId);
            List<Long> ids = service.list(sheetId).stream().filter(p -> f.equals(p.gradeOn(today)))
                    .map(Person::getId).toList();
            for (Long id : ids) {
                service.regrade(sheetId, id, t, user);
            }
            // Retroactive: every grade record of each person moved that is on the merged grade becomes the
            // other one, so all their claims, whatever their date, take the other grade from now on.
            for (Long id : ids) {
                service.replaceGrade(sheetId, id, f, t);
            }
            return ids.size();
        });
    }
}
