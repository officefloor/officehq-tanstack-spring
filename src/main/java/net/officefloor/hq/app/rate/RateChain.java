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
 * {@link #LEVELS} sheets up, each tagged with its level (see {@link Rate#inForce}).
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
        List<Rate> chain = new ArrayList<>(withOlder(sheetId));
        Set<String> seen = new HashSet<>(Set.of(sheetId));
        String at = sheetId;
        for (int level = 1; level <= LEVELS; level++) {
            String parent = sheets.findById(at).map(Sheet::getParent).orElse(null);
            if (parent == null || !seen.add(parent)) {
                break;
            }
            for (Rate r : withOlder(parent)) {
                chain.add(r.inherited(level));
            }
            at = parent;
        }
        return chain;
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
