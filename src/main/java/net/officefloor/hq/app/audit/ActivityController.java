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
 * "&lt;user&gt; &lt;EVENT&gt; &lt;count&gt;", sorted by user then event. Read from the audit file on each request.
 */
@RestController
@RequestMapping("/api/sheets/{sheetId}/activity")
public class ActivityController {

    private final Audit audit;

    public ActivityController(Audit audit) {
        this.audit = audit;
    }

    @GetMapping
    public List<String> activity(@PathVariable String sheetId) {
        Map<String, Map<String, Integer>> counts = new TreeMap<>();
        for (String line : audit.linesOf(sheetId.trim())) {
            String[] parts = line.split(" ");
            String user = null;
            for (int i = 2; i < parts.length; i++) {
                if (parts[i].startsWith("by=")) {
                    user = parts[i].substring(3);
                    break;
                }
            }
            if (user == null || user.isEmpty()) {
                continue;
            }
            counts.computeIfAbsent(user, u -> new TreeMap<>()).merge(parts[0], 1, Integer::sum);
        }
        List<String> out = new ArrayList<>();
        counts.forEach((user, events) -> events.forEach((event, n) -> out.add(user + " " + event + " " + n)));
        return out;
    }
}
