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
import net.officefloor.hq.app.sheet.SheetSources;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The rates that apply on a sheet: its own, then (for a grade with none in force on a date) its parent
 * sheet's, then the parent's parent, up to {@link #LEVELS_UP} levels up; then, for a sheet that was
 * cloned, the sheet it was cloned from (and so on up that sheet's parents and source).
 */
@Component
public class RateChain {

    /** How many parent levels a rate is looked up through. */
    public static final int LEVELS_UP = 3;

    private final RateRepository rates;
    private final SheetRepository sheets;
    private final RateVersionRepository versions;
    private final SheetSources sources;

    public RateChain(RateRepository rates, SheetRepository sheets, RateVersionRepository versions, SheetSources sources) {
        this.sources = sources;
        this.rates = rates;
        this.sheets = sheets;
        this.versions = versions;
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

    /** The sheets whose rates the sheet takes, nearest first: its parents (up to {@link #LEVELS_UP}),
     *  then, for a sheet that was cloned, the sheet it was cloned from and that sheet's own such sheets
     *  (each sheet once). */
    @Transactional(readOnly = true)
    public List<String> rateSheets(String sheetId) {
        Set<String> seen = new LinkedHashSet<>();
        seen.add(sheetId);
        collect(sheetId, seen);
        List<String> out = new ArrayList<>(seen);
        out.remove(0);
        return out;
    }

    private void collect(String sheetId, Set<String> seen) {
        for (String ancestor : ancestors(sheetId, LEVELS_UP)) {
            seen.add(ancestor);
        }
        String source = sources.sourceOf(sheetId);
        if (source != null && seen.add(source)) {
            collect(source, seen);
        }
    }

    /** The sheet's own rates (level 0, as stored), then each ancestor's as detached copies carrying
     *  their level; see {@link RollupService#rateOn}. */
    @Transactional(readOnly = true)
    public List<Rate> ratesFor(String sheetId) {
        List<Rate> all = new ArrayList<>(withVersions(sheetId));
        int level = 1;
        for (String ancestor : rateSheets(sheetId)) {
            for (Rate r : withVersions(ancestor)) {
                all.add(r.inherited(level));
            }
            level++;
        }
        return all;
    }

    /** The sheet's own rates; one with a forward-only version comes as a detached copy carrying its
     *  older versions (see {@link Rate#versionFor}). */
    private List<Rate> withVersions(String sheetId) {
        List<Rate> own = rates.findBySheetIdOrdered(sheetId);
        if (own.stream().noneMatch(r -> r.getForwardAfter() != null)) {
            return own;
        }
        List<RateVersion> older = versions.findBySheetIdOrderByVersionNoDescIdDesc(sheetId);
        List<Rate> out = new ArrayList<>();
        for (Rate r : own) {
            if (r.getForwardAfter() == null) {
                out.add(r);
                continue;
            }
            List<Rate> earlier = older.stream()
                    .filter(v -> v.getGrade().equals(r.getGrade())
                            && java.util.Objects.equals(v.getFromDate(), r.getFromDate()))
                    .map(RateVersion::asRate).toList();
            out.add(r.withEarlier(earlier));
        }
        return out;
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

    /** As {@link #inForce(String, String, LocalDate)}, for a claim added with {@code addedSeq}: a
     *  forward-only rate saved after the claim was added does not apply to it. */
    @Transactional(readOnly = true)
    public Optional<BigDecimal> inForce(String sheetId, String grade, LocalDate date, Long addedSeq) {
        return Optional.ofNullable(RollupService.rateOn(ratesFor(sheetId), grade, date, addedSeq));
    }
}
