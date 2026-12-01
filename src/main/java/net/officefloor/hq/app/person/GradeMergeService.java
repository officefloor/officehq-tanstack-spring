package net.officefloor.hq.app.person;

import java.time.LocalDate;
import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.access.AccessService;
import net.officefloor.hq.app.access.ActionRefusedException;
import net.officefloor.hq.app.access.Role;
import net.officefloor.hq.app.grade.GradeService;
import net.officefloor.hq.app.grade.InvalidGradeMergeException;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** A steward merges a grade into another: everyone whose grade in force today is the merged grade
 *  is given the other from the sheet's today, each as their editor's save would; then every grade
 *  record of theirs on the merged grade, whatever its date, becomes the other grade. */
@Service
public class GradeMergeService {

    private final PersonService people;
    private final PersonRepository repository;
    private final AccessService access;
    private final GradeService grades;
    private final SheetService sheets;
    private final Audit audit;
    private final RollupService rollup;

    public GradeMergeService(PersonService people, PersonRepository repository, AccessService access,
            GradeService grades, SheetService sheets, Audit audit, RollupService rollup) {
        this.rollup = rollup;
        this.people = people;
        this.repository = repository;
        this.access = access;
        this.grades = grades;
        this.sheets = sheets;
        this.audit = audit;
    }

    /** Merge `from` into `into`; how many people were moved. Refused for anyone but a steward, for
     *  the same grade twice, for a grade not of the sheet, and for a retired grade to merge into. */
    @Transactional
    public int merge(String sheetId, String user, String from, String into) {
        LocalDate today = sheets.today(sheetId);
        if (access.roleOf(sheetId, user) != Role.steward) {
            throw new ActionRefusedException("Only a steward may merge grades");
        }
        String f = from == null ? "" : from.trim().toUpperCase();
        String i = into == null ? "" : into.trim().toUpperCase();
        if (!grades.isGrade(sheetId, f) || !grades.isGrade(sheetId, i)) {
            throw new InvalidGradeMergeException("Not a grade of the sheet");
        }
        if (f.equals(i)) {
            throw new InvalidGradeMergeException("A grade cannot be merged into itself");
        }
        if (grades.isRetired(sheetId, i)) {
            throw new InvalidGradeMergeException("Grade " + i + " is retired");
        }
        List<Long> moving = repository.findBySheetIdOrderByListPositionAscIdAsc(sheetId).stream()
                .filter(p -> f.equals(p.gradeOn(today))).map(Person::getId).toList();
        RollupService.Snapshot before = rollup.capture(sheetId);
        audit.change("GRADE_MERGED", sheetId, user, "from=" + f, "into=" + i);
        for (Long id : moving) {
            people.regrade(sheetId, user, id, i);
        }
        // retroactive: every grade record of theirs on the merged grade becomes the other grade
        for (Long id : moving) {
            repository.findByIdAndSheetId(id, sheetId).ifPresent(p -> p.replaceGrade(f, i));
        }
        repository.flush();
        // the merge as a whole, from before it: what changed across everyone moved
        rollup.record(sheetId, user, before);
        return moving.size();
    }
}
