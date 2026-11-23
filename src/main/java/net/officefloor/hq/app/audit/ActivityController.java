package net.officefloor.hq.app.audit;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.officefloor.hq.app.Audit;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The sheet's activity: for every user and every event in the sheet's audit lines, one line
 * {@code <user> <EVENT> <count>}, sorted by user then event. It writes nothing.
 */
@RestController
@RequestMapping("/api/sheets/{sheetId}")
public class ActivityController {

    private final Audit audit;

    public ActivityController(Audit audit) {
        this.audit = audit;
    }

    @GetMapping("/activity")
    public List<String> activity(@PathVariable String sheetId) {
        Map<String, Map<String, Integer>> counts = new TreeMap<>();
        for (String line : audit.lines(sheetId.trim(), "")) {
            String[] parts = line.split(" ", 4);
            if (parts.length < 3 || !parts[2].startsWith("by=")) {
                continue;
            }
            counts.computeIfAbsent(parts[2].substring(3), u -> new TreeMap<>()).merge(parts[0], 1, Integer::sum);
        }
        List<String> out = new ArrayList<>();
        counts.forEach((user, events) -> events.forEach((event, n) -> out.add(user + " " + event + " " + n)));
        return out;
    }
}
