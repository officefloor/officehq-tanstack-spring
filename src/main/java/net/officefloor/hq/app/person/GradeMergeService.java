package net.officefloor.hq.app.person;

import java.time.LocalDate;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.grade.GradeService;
import net.officefloor.hq.app.role.Role;
import net.officefloor.hq.app.role.RoleService;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * Merge a grade into another: every person whose grade in force on the sheet's today is the merged
 * grade is given the other from the sheet's today, in list order, each exactly as saving the person
 * form would (its own PERSON_EDITED and rollup lines, in its own transaction), and then every grade
 * record of theirs on the merged grade, whatever its from-date, becomes the other; then the rollup lines
 * of the merge as a whole.
 */
@Service
public class GradeMergeService {

    private final PersonService service;
    private final PersonRepository people;
    private final GradeService grades;
    private final RoleService roles;
    private final SheetService sheets;
    private final Audit audit;
    private final RollupService rollup;

    public GradeMergeService(PersonService service, PersonRepository people, GradeService grades, RoleService roles,
            SheetService sheets, Audit audit, RollupService rollup) {
        this.rollup = rollup;
        this.service = service;
        this.people = people;
        this.grades = grades;
        this.roles = roles;
        this.sheets = sheets;
        this.audit = audit;
    }

    /**
     * Merge {@code from} into {@code into}; returns how many people were given {@code into}. Refused
     * (400) for a grade not on the sheet or the same grade twice, (409) for a user who is not a steward
     * or when {@code into} is retired.
     */
    public int merge(String sheetId, String from, String into, String by) {
        if (!grades.exists(sheetId, from) || !grades.exists(sheetId, into)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "no such grade");
        }
        if (from.equals(into)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a grade cannot be merged into itself");
        }
        if (roles.roleOf(sheetId, by) != Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "only a steward may merge grades");
        }
        grades.requireChoosable(sheetId, into);
        sheets.load(sheetId);
        LocalDate today = sheets.today(sheetId);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        audit.change("GRADE_MERGED", sheetId, by, "from", from, "into", into);
        int changed = 0;
        for (Person p : people.findBySheetIdOrderByPositionAscIdAsc(sheetId)) {
            if (!from.equals(p.gradeOn(today))) {
                continue;
            }
            try {
                service.grade(sheetId, p.getId(), p.getVersion(), into, by);
                // retroactive: every grade record of theirs on the merged grade becomes the other
                service.regrade(sheetId, p.getId(), from, into);
                changed++;
            } catch (ResponseStatusException refused) {
                // left as it is
            }
        }
        // the merge as a whole, against the sheet as it was before it: its rollup lines (none when
        // nothing moved)
        rollup.report(sheetId, by, before);
        return changed;
    }
}
