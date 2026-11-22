package net.officefloor.hq.app.auditview;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.officefloor.hq.app.Audit;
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

    public AuditViewService(Audit audit) {
        this.audit = audit;
    }

    /**
     * The sheet's audit lines, newest first, exactly as the file holds them. With a name, only the
     * lines carrying name=&lt;name&gt; or person=&lt;name&gt;, the name compared without surrounding
     * spaces and ignoring case.
     */
    public List<String> lines(String sheet, String name) {
        String sheetTag = " sheet=" + sheet + " ";
        String wanted = name == null ? "" : normal(name);
        List<String> all = audit.lines();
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
