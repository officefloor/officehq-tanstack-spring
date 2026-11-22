package net.officefloor.hq.app.grade;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.officefloor.hq.app.person.Grade;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** The grades a sheet has: the built-in A, B and C, then those the sheet added, in the order added. */
@Component
public class GradeCatalog {

    private final SheetGradeRepository added;

    public GradeCatalog(SheetGradeRepository added) {
        this.added = added;
    }

    /** Every grade of the sheet, in order. */
    @Transactional(readOnly = true)
    public List<Grade> of(String sheet) {
        List<Grade> all = new ArrayList<>(Grade.builtIn());
        added.codesAdded(sheet).forEach(c -> all.add(Grade.valueOf(c)));
        return all;
    }

    /** Every grade of any of the sheets, in order: each sheet's in turn, without repeats. */
    @Transactional(readOnly = true)
    public List<Grade> ofAll(Collection<String> sheets) {
        Set<Grade> all = new LinkedHashSet<>(Grade.builtIn());
        sheets.forEach(s -> all.addAll(of(s)));
        return List.copyOf(all);
    }

    /** Whether the sheet has the grade. */
    @Transactional(readOnly = true)
    public boolean has(String sheet, Grade grade) {
        return of(sheet).contains(grade);
    }

    /** Refuses a grade the sheet does not have. */
    public void require(String sheet, Grade grade) {
        if (!has(sheet, grade)) {
            throw new GradeUnknownException(sheet, grade);
        }
    }
}
