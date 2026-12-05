package net.officefloor.hq.app.rate;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The rates a sheet prices by: its own, then its parent's, its parent's parent's and so on, up to
 * {@link #LEVELS} sheets up; then, for a sheet made as a clone, those of the sheet it was cloned from,
 * taken the same way (its own, its parents', then its source's, and so on). Each is tagged with its
 * level (see {@link Rate#inForce}), counting on past the parents into the source's.
 */
@Component
public class RateChain {

    /** How many sheets up a rate is looked for. */
    public static final int LEVELS = 3;

    private final RateRepository rates;
    private final SheetRepository sheets;
    private final RateVersionRepository versions;

    public RateChain(RateRepository rates, SheetRepository sheets, RateVersionRepository versions) {
        this.versions = versions;
        this.rates = rates;
        this.sheets = sheets;
    }

    /**
     * The sheet's own rates (by grade then from-date), then each ancestor's, up to {@link #LEVELS} up;
     * each carries its older versions (a claim is priced by the newest version that applies to it).
     */
    @Transactional(readOnly = true)
    public List<Rate> of(String sheetId) {
        List<String> lineage = lineage(sheetId);
        List<Rate> chain = new ArrayList<>(withOlder(sheetId));
        for (int level = 1; level < lineage.size(); level++) {
            for (Rate r : withOlder(lineage.get(level))) {
                chain.add(r.inherited(level));
            }
        }
        return chain;
    }

    /**
     * The sheets a sheet's rates are looked for on, in order: the sheet, its parents up to
     * {@link #LEVELS} up, then (for a clone) the sheet it was cloned from and its own lineage the same
     * way. Each sheet appears once.
     */
    @Transactional(readOnly = true)
    public List<String> lineage(String sheetId) {
        List<String> lineage = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        String base = sheetId;
        while (base != null && seen.add(base)) {
            lineage.add(base);
            String at = base;
            for (int level = 1; level <= LEVELS; level++) {
                String parent = sheets.findById(at).map(Sheet::getParent).orElse(null);
                if (parent == null || !seen.add(parent)) {
                    break;
                }
                lineage.add(parent);
                at = parent;
            }
            base = sheets.findById(base).map(Sheet::getClonedFrom).orElse(null);
        }
        return lineage;
    }

    /** The sheet's own rates, each with its older versions attached (oldest first). */
    private List<Rate> withOlder(String sheetId) {
        List<Rate> own = rates.findBySheetIdOrderByGradeAscFromAscIdAsc(sheetId);
        if (own.stream().allMatch(r -> r.getVersion() <= 1)) {
            return own;
        }
        record Key(String grade, LocalDate from) {
        }
        Map<Key, List<RateVersion>> older = new HashMap<>();
        for (RateVersion v : versions.findBySheetIdOrderByGradeAscFromAscVersionAsc(sheetId)) {
            older.computeIfAbsent(new Key(v.getGrade(), v.getFrom()), k -> new ArrayList<>()).add(v);
        }
        for (Rate r : own) {
            r.setOlder(older.getOrDefault(new Key(r.getGrade(), r.getFrom()), List.of()));
        }
        return own;
    }
}
