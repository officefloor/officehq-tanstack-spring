package net.officefloor.hq.app.rollup;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheet}")
@Validated
public class SnapshotLineController {

    private final SnapshotLineRepository lines;
    private final RollupService rollup;
    private final SheetService sheets;

    public SnapshotLineController(SnapshotLineRepository lines, RollupService rollup, SheetService sheets) {
        this.lines = lines;
        this.sheets = sheets;
        this.rollup = rollup;
    }

    /**
     * Compares two snapshot dates: one line per person, in list order, {@code <name> <then> <now>}.
     * {@code then} is the due-total of the SNAPSHOT written when the sheet's today was changed away
     * from the from-date (empty when none); {@code now} likewise for the to-date, or the person's
     * due-total now when the to-date is blank. Each line is trimmed. A from-date left blank is the
     * sheet's today.
     */
    @GetMapping("/snapshot-compare")
    @Transactional(readOnly = true)
    public List<String> compare(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        LocalDate fromDay = from != null ? from : sheets.today(sheet);
        Map<Long, String> then = new HashMap<>();
        Map<Long, String> later = new HashMap<>();
        for (SnapshotLine l : lines.findBySheetIdOrderByIdAsc(sheet)) {
            // The latest SNAPSHOT written for the day wins.
            if (l.getDayLeft().equals(fromDay)) {
                then.put(l.getPersonId(), l.getDueTotal());
            }
            if (to != null && l.getDayLeft().equals(to)) {
                later.put(l.getPersonId(), l.getDueTotal());
            }
        }
        List<String> out = new ArrayList<>();
        for (RollupService.DueNow p : rollup.dueTotalsNow(sheet)) {
            String now = to == null ? p.dueTotal() : later.getOrDefault(p.id(), "");
            out.add((p.name() + " " + then.getOrDefault(p.id(), "") + " " + now).stripTrailing());
        }
        return out;
    }

    /** Each person's snapshot lines ({@code <the day being left> <due-total>}), oldest first, by person id. */
    @GetMapping("/snapshot-lines")
    @Transactional(readOnly = true)
    public Map<Long, List<String>> list(@PathVariable @NotBlank @Size(max = 100) String sheet) {
        Map<Long, List<String>> out = new LinkedHashMap<>();
        for (SnapshotLine l : lines.findBySheetIdOrderByIdAsc(sheet)) {
            out.computeIfAbsent(l.getPersonId(), k -> new ArrayList<>()).add(l.shown());
        }
        return out;
    }
}
