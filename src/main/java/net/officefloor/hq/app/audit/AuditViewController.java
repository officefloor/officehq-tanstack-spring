package net.officefloor.hq.app.audit;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.officefloor.hq.app.Audit;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The audit viewer: reads the sheet's lines from the audit file (it keeps no record of its own),
 * newest first, optionally only those about one person.
 */
@RestController
@RequestMapping("/api/sheets/{sheetId}/audit")
public class AuditViewController {

    /** A name= or person= field: its value runs up to the next " key=" field or the line's end. */
    private static final Pattern PERSON_FIELD =
            Pattern.compile("(?:^| )(?:name|person)=(.*?)(?= [A-Za-z][A-Za-z0-9_-]*=|$)");

    private final Audit audit;

    public AuditViewController(Audit audit) {
        this.audit = audit;
    }

    @GetMapping
    public List<String> lines(@PathVariable String sheetId, @RequestParam(required = false) String name) {
        List<String> lines = new ArrayList<>(audit.linesOf(sheetId.trim()));
        Collections.reverse(lines);
        String key = name == null ? "" : keyOf(name);
        if (key.isEmpty()) {
            return lines;
        }
        return lines.stream().filter(line -> isAbout(line, key)).toList();
    }

    /** Whether the line carries name=&lt;the name&gt; or person=&lt;the name&gt;, as names compare. */
    private static boolean isAbout(String line, String key) {
        Matcher m = PERSON_FIELD.matcher(line);
        while (m.find()) {
            if (keyOf(m.group(1)).equals(key)) {
                return true;
            }
        }
        return false;
    }

    private static String keyOf(String name) {
        return name.trim().toLowerCase(Locale.ROOT);
    }
}
