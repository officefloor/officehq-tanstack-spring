package net.officefloor.hq.app.rate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The rates that apply on a sheet: its own, then (for a grade with none in force on a date) its parent
 * sheet's, then the parent's parent, up to {@link #LEVELS_UP} levels up.
 */
@Component
public class RateChain {

    /** How many parent levels a rate is looked up through. */
    public static final int LEVELS_UP = 3;

    private final RateRepository rates;
    private final SheetRepository sheets;

    public RateChain(RateRepository rates, SheetRepository sheets) {
        this.rates = rates;
        this.sheets = sheets;
    }

    /** The sheet's ancestors, nearest first, up to {@code max} of them (stopping at a sheet seen already). */
    @Transactional(readOnly = true)
    public List<String> ancestors(String sheetId, int max) {
        Set<String> seen = new LinkedHashSet<>();
        seen.add(sheetId);
        List<String> up = new ArrayList<>();
        String at = sheetId;
        while (up.size() < max) {
            String parent = sheets.findById(at).map(Sheet::getParent).orElse(null);
            if (parent == null || !seen.add(parent)) {
                break;
            }
            up.add(parent);
            at = parent;
        }
        return up;
    }

    /** The sheet's own rates (level 0, as stored), then each ancestor's as detached copies carrying
     *  their level; see {@link RollupService#rateOn}. */
    @Transactional(readOnly = true)
    public List<Rate> ratesFor(String sheetId) {
        List<Rate> all = new ArrayList<>(rates.findBySheetIdOrdered(sheetId));
        int level = 1;
        for (String ancestor : ancestors(sheetId, LEVELS_UP)) {
            for (Rate r : rates.findBySheetIdOrdered(ancestor)) {
                all.add(r.inherited(level));
            }
            level++;
        }
        return all;
    }

    /** {@code own} (the sheet's rates, possibly as of a date) followed by its ancestors' current rates. */
    @Transactional(readOnly = true)
    public List<Rate> withAncestors(String sheetId, List<Rate> own) {
        List<Rate> all = new ArrayList<>(own);
        all.addAll(ratesFor(sheetId).stream().filter(r -> r.getLevel() > 0).toList());
        return all;
    }

    /** The grade's rate in force on the date on the sheet, through its parents; empty when none. */
    @Transactional(readOnly = true)
    public Optional<BigDecimal> inForce(String sheetId, String grade, LocalDate date) {
        return Optional.ofNullable(RollupService.rateOn(ratesFor(sheetId), grade, date));
    }
}
