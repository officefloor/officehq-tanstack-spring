package net.officefloor.hq.app.person;

import java.time.LocalDate;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.role.Role;
import net.officefloor.hq.app.role.RoleService;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * Merges one grade into another: GRADE_MERGED, then every person whose grade in force on the
 * sheet's today is the merged grade, in list order, is given the other grade from the sheet's
 * today exactly as the person form would save them (their name and terms as they are), each in its
 * own transaction through {@link PersonService#update}, so each writes the same PERSON_EDITED and
 * rollup lines; a person whose save is refused is left as they are. The merge is retroactive:
 * every grade record of a person it moved that is on the merged grade then becomes the other
 * (whatever its date), so all their claims use the other grade (frozen and statement-bound
 * figures stay as they are). Last, the figures the merge as a
 * whole moved are audited (a ROLLUP line per person whose figures moved, then TOTALS). Only a
 * steward may merge, and never a grade into itself.
 */
@Service
public class GradeMergeService {

    /** How many people were given the other grade. */
    public record Result(int changed) {
    }

    private final PersonService people;
    private final SheetService sheets;
    private final RoleService roles;
    private final Audit audit;
    private final RollupService rollup;

    public GradeMergeService(PersonService people, SheetService sheets, RoleService roles, Audit audit,
            RollupService rollup) {
        this.rollup = rollup;
        this.people = people;
        this.sheets = sheets;
        this.roles = roles;
        this.audit = audit;
    }

    /** Not one transaction: every person is saved (or refused) in its own. */
    public Result merge(String sheetId, String user, String from, String into) {
        String f = from == null ? "" : from.trim();
        String i = into == null ? "" : into.trim();
        if (!sheets.isGrade(sheetId, f) || !sheets.isGrade(sheetId, i)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Not a grade");
        }
        if (f.equals(i)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A grade cannot be merged into itself");
        }
        sheets.requireWriter(sheetId, user);
        if (roles.roleOf(sheetId, user) != Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only a steward can merge grades");
        }
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        audit.recordOnCommit("GRADE_MERGED sheet=" + sheetId + " by=" + user + " from=" + f + " into=" + i);
        LocalDate today = sheets.today(sheetId);
        int changed = 0;
        for (Person p : people.list(sheetId)) {
            if (!f.equals(p.gradeOn(today))) {
                continue;
            }
            try {
                people.update(sheetId, user, p.getId(), p.getVersion(), p.getName(), i, null, p.getTerms(),
                        p.getContact());
                // Retroactive: every grade record of theirs on the merged grade becomes the other.
                people.regrade(sheetId, p.getId(), f, i);
                changed++;
            } catch (ResponseStatusException e) {
                // refused: this person is left as they are
            }
        }
        rollup.recordChanges(sheetId, user, before);
        return new Result(changed);
    }
}
