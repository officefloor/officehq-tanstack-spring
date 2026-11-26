package net.officefloor.hq.app.sheet;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.officefloor.hq.app.rollup.RollupService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Loads a sheet by id, starting an empty one the first time an id is used, and keeps the sheet's
 * today. Any feature that needs "today" (a decision that depends on the date, or a default date)
 * asks {@link #today(String)}, never the real clock.
 */
@Service
public class SheetService {

    private final SheetRepository sheets;
    private final ClaimNumberCounterRepository counters;
    private final RollupService rollup;

    public SheetService(SheetRepository sheets, ClaimNumberCounterRepository counters, RollupService rollup) {
        this.sheets = sheets;
        this.counters = counters;
        this.rollup = rollup;
    }

    public Sheet load(String id, String user) {
        try {
            return loadOrCreate(id, user);
        } catch (DataIntegrityViolationException raced) {
            // Another user started the same sheet at the same moment: theirs is the sheet.
            return sheets.findById(id).orElseThrow(() -> raced);
        }
    }

    private Sheet loadOrCreate(String id, String user) {
        return sheets.findById(id).orElseGet(() -> sheets.saveAndFlush(new Sheet(id, user)));
    }

    /** The sheet's today; a sheet never loaded has none. */
    @Transactional(readOnly = true)
    public LocalDate today(String id) {
        return get(id).getToday();
    }

    @Transactional(readOnly = true)
    public Sheet get(String id) {
        return sheets.findById(id).orElseThrow(() -> new SheetNotFoundException(id));
    }

    /**
     * The sheet's descendants: its children (the sheets naming it as their parent), their children,
     * and so on, each once, breadth first. Empty when it has none.
     */
    @Transactional(readOnly = true)
    public List<String> descendants(String id) {
        Set<String> seen = new LinkedHashSet<>();
        List<String> frontier = new ArrayList<>(List.of(id));
        while (!frontier.isEmpty()) {
            List<String> next = new ArrayList<>();
            for (String at : frontier) {
                for (String child : sheets.childIdsOf(at)) {
                    if (!child.equals(id) && seen.add(child)) next.add(child);
                }
            }
            frontier = next;
        }
        return List.copyOf(seen);
    }

    /**
     * Gives out the next claim number of the sheet's tree (its root and all the root's
     * descendants) in fiscal year FY{@code fiscalYear}: the tree shares one sheet-wide sequence
     * per fiscal year, from 1, so this is the number after the last given in that year on any sheet
     * of the tree. The sheet and the tree's root stay locked until the calling transaction ends, so
     * two claims opened at the same moment anywhere in the tree get consecutive numbers.
     */
    @Transactional
    public long takeClaimNumber(String id, int fiscalYear) {
        sheets.findForUpdate(id).orElseThrow(() -> new SheetNotFoundException(id));
        String root = root(id);
        if (!root.equals(id)) {
            sheets.findForUpdate(root).orElseThrow(() -> new SheetNotFoundException(root));
        }
        long last = counters.lastAmong(treeOf(root), fiscalYear);
        ClaimNumberCounter counter = counters.findBySheetIdAndFiscalYear(id, fiscalYear)
                .orElseGet(() -> new ClaimNumberCounter(id, fiscalYear));
        long number = counter.takeAfter(last);
        counters.save(counter);
        return number;
    }

    /**
     * The other sheets of the sheet's whole tree (its root and all the root's descendants), the sheet
     * itself left out, by sheet id.
     */
    @Transactional(readOnly = true)
    public List<String> otherTreeSheets(String id) {
        return treeOf(root(id)).stream().filter(s -> !s.equals(id)).distinct().sorted().toList();
    }

    /** The root of the sheet's tree: its parent's parent ... up to the sheet with none. */
    private String root(String id) {
        Set<String> seen = new LinkedHashSet<>();
        String at = id;
        while (seen.add(at)) {
            String parent = sheets.findById(at).map(Sheet::getParentId).orElse(null);
            if (parent == null || sheets.findById(parent).isEmpty()) break;
            at = parent;
        }
        return at;
    }

    /** The root and all its descendants. */
    private List<String> treeOf(String root) {
        List<String> tree = new ArrayList<>(List.of(root));
        tree.addAll(descendants(root));
        return tree;
    }

    /**
     * Gives out the sheet's next settle batch number, locking the sheet until the calling
     * transaction ends so two bulk settles at once get consecutive numbers.
     */
    @Transactional
    public int takeSettleBatch(String id) {
        Sheet sheet = sheets.findForUpdate(id).orElseThrow(() -> new SheetNotFoundException(id));
        return sheet.takeSettleBatch();
    }

    /** Refuses (409) any change to an archived sheet. */
    @Transactional(readOnly = true)
    public void requireNotArchived(String id) {
        if (get(id).isArchived()) {
            throw new SheetArchivedException(id);
        }
    }

    /** Locks the sheet until the calling transaction ends. */
    @Transactional
    public void lock(String id) {
        sheets.findForUpdate(id).orElseThrow(() -> new SheetNotFoundException(id));
    }

    /** Sets the sheet's today alone, recording nothing (the caller records what it moved). */
    @Transactional
    public Sheet setTodayOnly(String id, LocalDate today) {
        Sheet sheet = get(id);
        sheet.setToday(today);
        sheets.flush();
        return sheet;
    }
}
