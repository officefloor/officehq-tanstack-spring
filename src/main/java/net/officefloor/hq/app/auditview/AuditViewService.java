package net.officefloor.hq.app.auditview;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.TreeSet;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;

/**
 * Reads the audit file back for one sheet. It keeps no record of its own: every answer is what the
 * file holds at the time of asking.
 */
@Service
public class AuditViewService {

    /** The start of the field after a value: a space, then a field name and "=". */
    private static final Pattern NEXT_FIELD = Pattern.compile(" [A-Za-z][A-Za-z0-9_-]*=");

    /** The fields that name the person a line is about. */
    private static final List<String> PERSON_FIELDS = List.of(" name=", " person=");

    private final Audit audit;
    private final PersonRepository people;
    private final SheetService sheets;

    public AuditViewService(Audit audit, PersonRepository people, SheetService sheets) {
        this.audit = audit;
        this.people = people;
        this.sheets = sheets;
    }

    /**
     * The sheet's audit lines, newest first, exactly as the file holds them. With a name, only the
     * lines carrying name=&lt;name&gt; or person=&lt;name&gt;, the name compared without surrounding
     * spaces and ignoring case, followed by the matching lines of each of the sheet's descendants
     * (each sheet's lines newest first, the sheets by id). When that person was transferred here, the lines about them from the
     * sheet they came from follow, newest first, exactly as the file holds them.
     */
    public List<String> lines(String sheet, String name) {
        String wanted = name == null ? "" : normal(name);
        List<String> all = audit.lines();
        List<String> shown = sheetLines(all, sheet, wanted);
        if (!wanted.isEmpty()) {
            for (String descendant : descendants(sheet)) {
                shown.addAll(sheetLines(all, descendant, wanted));
            }
            people.findBySheetIdAndNameKey(sheet, Person.keyOf(name))
                    .map(Person::getOriginSheet)
                    .filter(origin -> !origin.equals(sheet))
                    .ifPresent(origin -> shown.addAll(sheetLines(all, origin, wanted)));
        }
        return shown;
    }

    /** The sheet's descendants (children, their children, ...), each once, by id; never the sheet itself. */
    private Set<String> descendants(String sheet) {
        Set<String> seen = new LinkedHashSet<>(List.of(sheet));
        Deque<String> todo = new ArrayDeque<>(List.of(sheet));
        while (!todo.isEmpty()) {
            for (String child : sheets.children(todo.poll())) {
                if (seen.add(child)) {
                    todo.add(child);
                }
            }
        }
        seen.remove(sheet);
        return new TreeSet<>(seen);
    }

    /** The sheet's lines, newest first; with a wanted name, only those about that person. */
    private static List<String> sheetLines(List<String> all, String sheet, String wanted) {
        String sheetTag = " sheet=" + sheet + " ";
        List<String> shown = new ArrayList<>();
        for (int i = all.size() - 1; i >= 0; i--) {
            String line = all.get(i);
            if (!(line + " ").contains(sheetTag)) {
                continue;
            }
            if (!wanted.isEmpty() && !isAbout(line, wanted)) {
                continue;
            }
            shown.add(line);
        }
        return shown;
    }

    private static boolean isAbout(String line, String wanted) {
        for (String field : PERSON_FIELDS) {
            int at = line.indexOf(field);
            while (at >= 0) {
                int start = at + field.length();
                Matcher next = NEXT_FIELD.matcher(line);
                int end = next.find(start) ? next.start() : line.length();
                if (normal(line.substring(start, end)).equals(wanted)) {
                    return true;
                }
                at = line.indexOf(field, start);
            }
        }
        return false;
    }

    private static String normal(String name) {
        return name.strip().toLowerCase(Locale.ROOT);
    }
}
