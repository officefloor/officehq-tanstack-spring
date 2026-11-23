package net.officefloor.hq.app.rate;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * A sheet's rates together with its ancestors': when a grade has no rate in force on a date on the
 * sheet, its parent's rate for that grade and date is used, then the parent's parent, up to
 * {@link #LEVELS} levels up.
 */
@Component
public class RateChain {

    /** How many levels up a rate is looked for. */
    public static final int LEVELS = 3;

    private final RateRepository rates;
    private final SheetRepository sheets;

    public RateChain(RateRepository rates, SheetRepository sheets) {
        this.rates = rates;
        this.sheets = sheets;
    }

    /** The sheet's own rates, then each ancestor's (nearest first, up to {@link #LEVELS} levels). */
    @Transactional(readOnly = true)
    public List<List<Rate>> of(String sheetId) {
        List<List<Rate>> chain = new ArrayList<>();
        chain.add(rates.findBySheetIdOrderByGradeAscFromDateAsc(sheetId));
        for (String id : ancestors(sheetId)) {
            chain.add(rates.findBySheetIdOrderByGradeAscFromDateAsc(id));
        }
        return chain;
    }

    /** The sheet's ancestors' ids as linked now, nearest first, up to {@link #LEVELS} levels. */
    @Transactional(readOnly = true)
    public List<String> ancestors(String sheetId) {
        return ancestors(sheetId, s -> sheets.findById(s).map(Sheet::getParentId).orElse(null));
    }

    /** The sheet's ancestors' ids, nearest first, up to {@link #LEVELS} levels (stopping at a loop). */
    public static List<String> ancestors(String sheetId, Function<String, String> parentOf) {
        List<String> out = new ArrayList<>();
        String at = sheetId;
        for (int i = 0; i < LEVELS; i++) {
            String parent = parentOf.apply(at);
            if (parent == null || parent.equals(sheetId) || out.contains(parent)) {
                break;
            }
            out.add(parent);
            at = parent;
        }
        return out;
    }

    /** The grade's rate in force on a day: the sheet's own, else the nearest ancestor's. */
    public static Optional<Rate> inForce(List<List<Rate>> chain, String grade, LocalDate day) {
        for (List<Rate> level : chain) {
            Optional<Rate> r = RateService.inForce(level, grade, day);
            if (r.isPresent()) {
                return r;
            }
        }
        return Optional.empty();
    }
}
