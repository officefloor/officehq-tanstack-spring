package net.officefloor.hq.app.person;

import java.time.LocalDate;
import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.grade.GradeService;
import net.officefloor.hq.app.role.RoleService;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/** A steward merges one grade into another: GRADE_MERGED is recorded, then every person whose grade
 *  in force on the sheet's today is the merged grade, in list order, is given the other grade from
 *  the sheet's today exactly as saving the person form would (name, terms and contact kept), each
 *  with its own PERSON_EDITED and rollup lines, and then every grade record of theirs on the merged
 *  grade becomes the other (retroactive: all their claims, whatever their date, take the other
 *  grade; frozen figures and those bound by a statement are kept); then the rollup lines of the merge as a whole. Refused (409), writing nothing, for anyone but a
 *  steward, for the same grade twice, for a retired grade to merge into, or on an archived sheet;
 *  (400) for a grade that is not one of the grades. */
@Service
public class GradeMergeService {

    /** The merge done: the grades and how many people were moved. */
    public record Result(String from, String into, int moved) {}

    private final PersonService people;
    private final RoleService roles;
    private final GradeService grades;
    private final SheetService sheets;
    private final Audit audit;
    private final RollupService rollup;

    public GradeMergeService(PersonService people, RoleService roles, GradeService grades, SheetService sheets,
            Audit audit, RollupService rollup) {
        this.rollup = rollup;
        this.people = people;
        this.roles = roles;
        this.grades = grades;
        this.sheets = sheets;
        this.audit = audit;
    }

    /** Not one transaction: each person is saved in its own (see PersonService.update), as the
     *  person form would. */
    public Result merge(String sheetId, String user, String from, String into) {
        grades.requireGrade(sheetId, from);
        grades.requireGrade(sheetId, into);
        LocalDate today = sheets.load(sheetId, user).getToday();
        if (roles.isArchived(sheetId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the sheet is archived");
        }
        if (!roles.isSteward(sheetId, user)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "only a steward may merge grades");
        }
        if (from.equals(into)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a grade cannot be merged into itself");
        }
        grades.requireNotRetired(sheetId, into);
        List<Person> moving = people.list(sheetId, user).stream()
                .filter(p -> from.equals(p.gradeOn(today)))
                .toList();
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        audit.recordChange("GRADE_MERGED sheet=" + sheetId + " by=" + user + " from=" + from + " into=" + into);
        int moved = 0;
        for (Person p : moving) {
            try {
                people.update(sheetId, user, p.getId(), p.getName(), into, today, p.getTerms(), p.getContact(), null);
                // Retroactive: every grade record of theirs on the merged grade becomes the other.
                people.regradeAll(sheetId, p.getId(), from, into);
                moved++;
            } catch (ResponseStatusException refused) {
                // Left as it is.
            }
        }
        // Then how the merge as a whole moved the sheet's figures.
        rollup.recordMoves(sheetId, user, before);
        return new Result(from, into, moved);
    }
}
