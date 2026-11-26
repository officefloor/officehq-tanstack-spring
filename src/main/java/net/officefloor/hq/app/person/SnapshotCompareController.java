package net.officefloor.hq.app.person;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.rollup.RollupService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Compares two snapshot dates: per person, in list order, the due-total of the SNAPSHOT written when
 * the sheet's today was changed away from the from-date ({@code then}, empty when there is none) and
 * likewise for the to-date ({@code now}), or the person's due-total now when no to-date is given.
 */
@RestController
public class SnapshotCompareController {

    /** One person's line: their name, the due-total then and the due-total now (either may be empty). */
    public record CompareLine(String name, String then, String now) {}

    private final RollupService rollup;
    private final PersonSnapshotRepository snapshots;

    public SnapshotCompareController(RollupService rollup, PersonSnapshotRepository snapshots) {
        this.rollup = rollup;
        this.snapshots = snapshots;
    }

    @GetMapping("/api/sheets/{sheetId}/snapshot-compare")
    @Transactional(readOnly = true)
    public List<CompareLine> compare(@PathVariable String sheetId,
                                     @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                     @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        // The last snapshot written for each person on each day (oldest first, so later ones win).
        Map<Long, Map<LocalDate, String>> byPerson = new HashMap<>();
        for (PersonSnapshot s : snapshots.findBySheetIdOrderByIdAsc(sheetId)) {
            byPerson.computeIfAbsent(s.getPersonId(), k -> new HashMap<>()).put(s.getDay(), s.getDueTotal());
        }
        List<CompareLine> lines = new ArrayList<>();
        for (var e : rollup.current(sheetId).people().entrySet()) {
            Map<LocalDate, String> days = byPerson.getOrDefault(e.getKey(), Map.of());
            String then = from == null ? "" : days.getOrDefault(from, "");
            String now = to == null ? e.getValue().dueTotal() : days.getOrDefault(to, "");
            lines.add(new CompareLine(e.getValue().name(), then, now));
        }
        return lines;
    }
}
