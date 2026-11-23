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
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Compares two snapshot dates: one line {@code <name> <then> <now>} per person, in list order.
 * {@code then} is the due-total of the SNAPSHOT written when the sheet's today was changed away from
 * the from-date (empty when there is none); {@code now} likewise for the to-date, or the person's
 * due-total now when no to-date is given. When a day was left more than once, the latest snapshot
 * counts. Each line is trimmed. It writes nothing.
 */
@RestController
@RequestMapping("/api/sheets/{sheetId}")
public class SnapshotCompareController {

    private final PersonRepository people;
    private final PersonSnapshotRepository snapshots;
    private final RollupService rollup;

    public SnapshotCompareController(PersonRepository people, PersonSnapshotRepository snapshots,
            RollupService rollup) {
        this.people = people;
        this.snapshots = snapshots;
        this.rollup = rollup;
    }

    @GetMapping("/snapshot-compare")
    @Transactional(readOnly = true)
    public List<String> compare(@PathVariable String sheetId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        String sheet = sheetId.trim();
        Map<Long, String> then = new HashMap<>();
        Map<Long, String> now = new HashMap<>();
        // Oldest first, so the latest snapshot of a day wins.
        for (PersonSnapshot s : snapshots.findBySheetIdOrderByIdAsc(sheet)) {
            if (from != null && s.getDay().equals(from)) {
                then.put(s.getPersonId(), s.getDueTotal());
            }
            if (to != null && s.getDay().equals(to)) {
                now.put(s.getPersonId(), s.getDueTotal());
            }
        }
        RollupService.Snapshot current = to == null ? rollup.snapshot(sheet) : null;
        List<String> out = new ArrayList<>();
        for (Person p : people.findBySheetIdOrderByPositionAscIdAsc(sheet)) {
            String a = then.getOrDefault(p.getId(), "");
            String b;
            if (current != null) {
                RollupService.Figures f = current.people().get(p.getId());
                b = f == null ? "" : f.due() == null ? "n/a" : f.due().toPlainString();
            } else {
                b = now.getOrDefault(p.getId(), "");
            }
            out.add((p.getName() + " " + a + " " + b).trim().replaceAll(" +", " "));
        }
        return out;
    }
}
