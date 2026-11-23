package net.officefloor.hq.app.rate;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * A sheet's rates together with its ancestors': when a grade has no rate in force on a date on the
 * sheet, its parent's rate for that grade and date is used, then the parent's parent, up to
 * {@link #LEVELS} levels up; with none there either, a cloned sheet uses the sheet it was cloned
 * from (and so on up that sheet's parents and source).
 */
@Component
public class RateChain {

    /** How many levels up a rate is looked for. */
    public static final int LEVELS = 3;

    private final RateRepository rates;
    private final SheetRepository sheets;
    private final RateVersionRepository versions;

    public RateChain(RateRepository rates, SheetRepository sheets, RateVersionRepository versions) {
        this.versions = versions;
        this.rates = rates;
        this.sheets = sheets;
    }

    /** The sheet's own rates, then each ancestor's (nearest first, up to {@link #LEVELS} levels). */
    @Transactional(readOnly = true)
    public List<List<Rate>> of(String sheetId) {
        List<List<Rate>> chain = new ArrayList<>();
        chain.add(withOlder(rates.findBySheetIdOrderByGradeAscFromDateAsc(sheetId)));
        for (String id : ancestors(sheetId)) {
            chain.add(withOlder(rates.findBySheetIdOrderByGradeAscFromDateAsc(id)));
        }
        return chain;
    }

    /** The rates with their older versions loaded (newest first), so that a claim a forward-only
     *  version does not apply to can take the older one that does (see {@link Rate#forClaim}). */
    public List<Rate> withOlder(List<Rate> sheetRates) {
        for (Rate r : sheetRates) {
            if (r.getVersion() > 1) {
                List<RateVersion> older = new ArrayList<>(versions.findByRateIdOrderByVersionAsc(r.getId()));
                java.util.Collections.reverse(older);
                r.setOlder(older);
            }
        }
        return sheetRates;
    }

    /** The sheet's ancestors' ids as linked now, nearest first: its parents (up to {@link #LEVELS}
     *  levels), then the sheet it was cloned from and that one's ancestors in turn. */
    @Transactional(readOnly = true)
    public List<String> ancestors(String sheetId) {
        return ancestors(sheetId, s -> sheets.findById(s).map(Sheet::getParentId).orElse(null),
                s -> sheets.findById(s).map(Sheet::getClonedFrom).orElse(null));
    }

    /** The sheet's ancestors' ids, nearest first, up to {@link #LEVELS} levels (stopping at a loop). */
    public static List<String> ancestors(String sheetId, Function<String, String> parentOf) {
        return ancestors(sheetId, parentOf, s -> null);
    }

    /** The sheet's ancestors' ids, nearest first: its parents up to {@link #LEVELS} levels, then the
     *  sheet it was cloned from followed by that sheet's ancestors (each sheet once, stopping at a loop). */
    public static List<String> ancestors(String sheetId, Function<String, String> parentOf,
            Function<String, String> sourceOf) {
        List<String> out = new ArrayList<>();
        String base = sheetId;
        while (true) {
            String at = base;
            for (int i = 0; i < LEVELS; i++) {
                String parent = parentOf.apply(at);
                if (parent == null || parent.equals(sheetId) || out.contains(parent)) {
                    break;
                }
                out.add(parent);
                at = parent;
            }
            String source = sourceOf.apply(base);
            if (source == null || source.equals(sheetId) || out.contains(source)) {
                return out;
            }
            out.add(source);
            base = source;
        }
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

    /** The grade's rate that applies to a claim on its date: the sheet's own, else the nearest
     *  ancestor's; forward-only rates saved after the claim was added are left out. */
    public static Optional<Rate> forClaim(List<List<Rate>> chain, String grade, Claim claim) {
        for (List<Rate> level : chain) {
            Optional<Rate> r = RateService.forClaim(level, grade, claim);
            if (r.isPresent()) {
                return r;
            }
        }
        return Optional.empty();
    }
}
