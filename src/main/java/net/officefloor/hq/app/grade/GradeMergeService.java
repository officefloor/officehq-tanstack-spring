package net.officefloor.hq.app.grade;

import java.time.LocalDate;
import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.access.AccessService;
import net.officefloor.hq.app.person.Grade;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonService;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * A steward merges one grade into another: GRADE_MERGED is written, then every person whose grade
 * in force on the sheet's today is the merged grade is given the other from the sheet's today,
 * each exactly as the person form would (PERSON_EDITED and the rollup lines), in list order;
 * the merge as a whole is then followed by the figures it moved. The
 * merge is one change: refused (the same grade twice, anyone but a steward, an archived sheet, or
 * any person who cannot be changed), it writes nothing.
 */
@Service
public class GradeMergeService {

    /** How many people were given the other grade. */
    public record Result(int merged) {
    }

    private final PersonService people;
    private final RollupService rollup;
    private final AccessService access;
    private final SheetService sheets;
    private final Audit audit;
    private final GradeCatalog catalog;

    public GradeMergeService(PersonService people, RollupService rollup, AccessService access, SheetService sheets,
            Audit audit, GradeCatalog catalog) {
        this.catalog = catalog;
        this.people = people;
        this.rollup = rollup;
        this.access = access;
        this.sheets = sheets;
        this.audit = audit;
    }

    @Transactional
    public Result merge(String sheet, String user, Grade from, Grade into) {
        sheets.requireNotArchived(sheet);
        if (from == into) {
            throw new GradeMergeRefusedException("A grade may not be merged into itself");
        }
        if (!access.isSteward(sheet, user)) {
            throw new GradeMergeRefusedException("Only a steward may merge grades");
        }
        // the merge is itself one change: its figures follow those of each person it moves
        return rollup.change(sheet, user, () -> mergeAll(sheet, user, from, into));
    }

    private Result mergeAll(String sheet, String user, Grade from, Grade into) {
        people.requireGradeOpen(sheet, into);
        catalog.require(sheet, from);
        LocalDate today = sheets.today(sheet);
        audit.recordOnCommit("GRADE_MERGED sheet=" + sheet + " by=" + user.strip() + " from=" + from + " into=" + into);
        List<Long> chosen = people.list(sheet).stream().filter(p -> p.gradeOn(today) == from).map(Person::getId)
                .toList();
        for (Long id : chosen) {
            rollup.change(sheet, user, () -> {
                // the person as the store holds them now, as a freshly opened editor would
                Person p = people.list(sheet).stream().filter(x -> x.getId().equals(id)).findFirst().orElseThrow();
                return people.update(sheet, user, id, p.getVersion(), p.getName(), into, today, p.termsOn(today));
            });
        }
        return new Result(chosen.size());
    }
}
