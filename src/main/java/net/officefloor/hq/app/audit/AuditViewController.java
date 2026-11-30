package net.officefloor.hq.app.audit;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The audit viewer: reads the sheet's lines from the audit file (it keeps no record of its own),
 * newest first, optionally only those about one person. For a person transferred in from another
 * sheet, this sheet's lines about them are followed by the lines about them from the sheet they came
 * from (up to their transfer here), newest first, each as that sheet's file holds it.
 */
@RestController
@RequestMapping("/api/sheets/{sheetId}/audit")
public class AuditViewController {

    /** A name= or person= field: its value runs up to the next " key=" field or the line's end. */
    private static final Pattern PERSON_FIELD =
            Pattern.compile("(?:^| )(?:name|person)=(.*?)(?= [A-Za-z][A-Za-z0-9_-]*=|$)");

    private final Audit audit;
    private final PersonRepository people;

    public AuditViewController(Audit audit, PersonRepository people) {
        this.audit = audit;
        this.people = people;
    }

    @GetMapping
    public List<String> lines(@PathVariable String sheetId, @RequestParam(required = false) String name) {
        List<String> lines = new ArrayList<>(audit.linesOf(sheetId.trim()));
        Collections.reverse(lines);
        String key = name == null ? "" : keyOf(name);
        if (key.isEmpty()) {
            return lines;
        }
        String sheet = sheetId.trim();
        List<String> about = new ArrayList<>(lines.stream().filter(line -> isAbout(line, key)).toList());
        String origin = people.findBySheetIdAndNameOrAlias(sheet, name)
                .map(Person::getOriginSheet).orElse(null);
        if (origin != null && !origin.equals(sheet)) {
            about.addAll(originLines(origin, sheet, key));
        }
        return about;
    }

    /** The origin sheet's lines about the person, newest first, from their transfer to `sheet` back. */
    private List<String> originLines(String origin, String sheet, String key) {
        List<String> lines = new ArrayList<>(audit.linesOf(origin));
        int end = lines.size();
        for (int i = lines.size() - 1; i >= 0; i--) {
            String line = lines.get(i);
            if (line.startsWith("PERSON_TRANSFERRED ") && isAbout(line, key)
                    && (line.endsWith(" to=" + sheet) || line.contains(" to=" + sheet + " "))) {
                end = i + 1;
                break;
            }
        }
        List<String> before = new ArrayList<>(lines.subList(0, end));
        Collections.reverse(before);
        return before.stream().filter(line -> isAbout(line, key)).toList();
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
