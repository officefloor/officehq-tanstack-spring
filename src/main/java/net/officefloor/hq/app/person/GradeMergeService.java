package net.officefloor.hq.app.person;

import java.time.LocalDate;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.grade.GradeService;
import net.officefloor.hq.app.grade.UnknownGradeException;
import net.officefloor.hq.app.role.PermissionDeniedException;
import net.officefloor.hq.app.role.Role;
import net.officefloor.hq.app.role.RoleService;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * A steward merges one grade into another: every person whose grade in force on the sheet's today
 * is the merged grade is given the other from the sheet's today, in list order, each saved exactly
 * as the person form would (so each writes its PERSON_EDITED and rollup lines). It is one change:
 * when any save is refused, nothing is stored. After those saves come the rollup lines of the merge as
 * a whole. Refused (403) to anyone but a steward, and (400) for
 * an unknown grade or the same grade twice.
 */
@Service
public class GradeMergeService {

    /** How many people were given the other grade. */
    public record Result(int changed) {}

    private final PersonService service;
    private final RoleService roles;
    private final SheetService sheets;
    private final Audit audit;
    private final RollupService rollup;

    public GradeMergeService(PersonService service, RoleService roles, SheetService sheets, Audit audit,
                             RollupService rollup) {
        this.rollup = rollup;
        this.service = service;
        this.roles = roles;
        this.sheets = sheets;
        this.audit = audit;
    }

    @Transactional
    public Result merge(String sheetId, String user, String from, String into) {
        String by = user.strip();
        roles.requireEditor(sheetId, by);
        if (roles.roleOf(sheetId, by) != Role.STEWARD) {
            throw new PermissionDeniedException(by + " is not a steward: only a steward may merge grades");
        }
        String f = from == null ? "" : from.strip();
        String i = into == null ? "" : into.strip();
        if (!GradeService.GRADES.contains(f)) throw new UnknownGradeException("No grade " + f);
        if (!GradeService.GRADES.contains(i)) throw new UnknownGradeException("No grade " + i);
        if (f.equals(i)) throw new UnknownGradeException("A grade may not be merged into itself");
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        LocalDate today = sheets.today(sheetId);
        audit.recordOnCommit("GRADE_MERGED sheet=" + sheetId + " by=" + by + " from=" + f + " into=" + i);
        int changed = 0;
        for (Person p : service.list(sheetId)) {
            if (!f.equals(p.gradeOn(today))) continue;
            service.editKeepingTerms(sheetId, by, p.getId(), null, p.getName(), i, null, p.getContact());
            changed++;
        }
        // then the figures the merge as a whole moved
        rollup.recordChanges(sheetId, by, before);
        return new Result(changed);
    }
}
