package net.officefloor.hq.app.auditview;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.officefloor.hq.app.Audit;
import org.springframework.stereotype.Service;

/**
 * Counts the sheet's audit lines (those carrying sheet=&lt;id&gt; by=&lt;user&gt;) by user and event
 * (the line's first word), read from the audit file as it is now — it keeps no record of its own.
 */
@Service
public class ActivityService {

    private static final Pattern SHEET_BY = Pattern.compile(" sheet=(\\S+) by=(\\S+)");

    private final Audit audit;

    public ActivityService(Audit audit) {
        this.audit = audit;
    }

    /** One line "&lt;user&gt; &lt;EVENT&gt; &lt;count&gt;" per user and event, sorted by user then event. */
    public List<String> lines(String sheetId) {
        Map<String, Map<String, Integer>> counts = new TreeMap<>();
        for (String line : audit.lines()) {
            Matcher m = SHEET_BY.matcher(line);
            if (!m.find() || !m.group(1).equals(sheetId)) {
                continue;
            }
            int space = line.indexOf(' ');
            String event = line.substring(0, space);
            counts.computeIfAbsent(m.group(2), u -> new TreeMap<>()).merge(event, 1, Integer::sum);
        }
        List<String> out = new ArrayList<>();
        counts.forEach((user, events) -> events.forEach((event, n) -> out.add(user + " " + event + " " + n)));
        return out;
    }
}
