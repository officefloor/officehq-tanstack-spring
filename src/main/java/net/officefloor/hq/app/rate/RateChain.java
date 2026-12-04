package net.officefloor.hq.app.rate;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The rates a sheet prices by: its own, then its parent's, its parent's parent's and so on, up to
 * {@link #LEVELS} sheets up, each tagged with its level (see {@link Rate#inForce}).
 */
@Component
public class RateChain {

    /** How many sheets up a rate is looked for. */
    public static final int LEVELS = 3;

    private final RateRepository rates;
    private final SheetRepository sheets;

    public RateChain(RateRepository rates, SheetRepository sheets) {
        this.rates = rates;
        this.sheets = sheets;
    }

    /** The sheet's own rates (by grade then from-date), then each ancestor's, up to {@link #LEVELS} up. */
    @Transactional(readOnly = true)
    public List<Rate> of(String sheetId) {
        List<Rate> chain = new ArrayList<>(rates.findBySheetIdOrderByGradeAscFromAscIdAsc(sheetId));
        Set<String> seen = new HashSet<>(Set.of(sheetId));
        String at = sheetId;
        for (int level = 1; level <= LEVELS; level++) {
            String parent = sheets.findById(at).map(Sheet::getParent).orElse(null);
            if (parent == null || !seen.add(parent)) {
                break;
            }
            for (Rate r : rates.findBySheetIdOrderByGradeAscFromAscIdAsc(parent)) {
                chain.add(r.inherited(level));
            }
            at = parent;
        }
        return chain;
    }
}
