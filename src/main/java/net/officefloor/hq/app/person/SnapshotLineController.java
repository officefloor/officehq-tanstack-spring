package net.officefloor.hq.app.person;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetRepository;

/** The snapshot lines written for the sheet's people. */
@RestController
@RequestMapping("/api/sheets/{sheetId}/snapshot-lines")
public class SnapshotLineController {

    /** One snapshot line: the person, the day being left, their due-total then. */
    public record SnapshotLineView(long personId, LocalDate day, String dueTotal) {
    }

    /** One compared line: the person's name and their due-total at each of the two dates. */
    public record CompareLine(long personId, String name, String then, String now, String text) {
    }

    private final SnapshotLineRepository lines;

    private final RollupService rollup;

    private final SheetRepository sheets;

    public SnapshotLineController(SnapshotLineRepository lines, RollupService rollup, SheetRepository sheets) {
        this.lines = lines;
        this.rollup = rollup;
        this.sheets = sheets;
    }

    /** Every snapshot line of the sheet, oldest first. */
    @GetMapping
    @Transactional(readOnly = true)
    public List<SnapshotLineView> list(@PathVariable String sheetId) {
        return lines.findBySheetIdOrderByIdAsc(sheetId).stream()
                .map(l -> new SnapshotLineView(l.getPersonId(), l.getDay(), l.getDueTotal()))
                .toList();
    }

    /**
     * Compare two snapshot dates, per person in list order: the due-total of the snapshot written when the
     * sheet's today was changed away from the from-date (the latest such, empty when there is none), and
     * likewise for the to-date, or the person's due-total now when the to-date is blank. A blank from-date
     * is the sheet's today.
     */
    @GetMapping("/compare")
    @Transactional(readOnly = true)
    public List<CompareLine> compare(@PathVariable String sheetId,
            @RequestParam(required = false, defaultValue = "") String from,
            @RequestParam(required = false, defaultValue = "") String to) {
        LocalDate today = sheets.findById(sheetId).map(Sheet::getToday).orElse(null);
        LocalDate fromDay = from.isBlank() ? today : LocalDate.parse(from.strip());
        LocalDate toDay = to.isBlank() ? null : LocalDate.parse(to.strip());
        Map<Long, String> atFrom = new HashMap<>();
        Map<Long, String> atTo = new HashMap<>();
        for (SnapshotLine l : lines.findBySheetIdOrderByIdAsc(sheetId)) {
            // Oldest first, so the latest snapshot for a day wins.
            if (fromDay != null && fromDay.equals(l.getDay())) {
                atFrom.put(l.getPersonId(), l.getDueTotal());
            }
            if (toDay != null && toDay.equals(l.getDay())) {
                atTo.put(l.getPersonId(), l.getDueTotal());
            }
        }
        return rollup.snapshot(sheetId).people().entrySet().stream().map(e -> {
            long id = e.getKey();
            String then = atFrom.getOrDefault(id, "");
            String now = toDay == null ? e.getValue().dueTotal() : atTo.getOrDefault(id, "");
            String text = (e.getValue().name() + " " + then + " " + now).stripTrailing();
            return new CompareLine(id, e.getValue().name(), then, now, text);
        }).toList();
    }
}
