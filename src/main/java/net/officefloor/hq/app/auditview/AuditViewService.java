package net.officefloor.hq.app.auditview;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.people.Person;
import org.springframework.stereotype.Service;

/**
 * Reads the sheet's lines back out of the audit file — it keeps no record of its own. A line is the
 * sheet's when it carries sheet=&lt;id&gt; by=...; one is about a person when it carries
 * name=&lt;the name&gt; or person=&lt;the name&gt;, names compared as people's names are.
 */
@Service
public class AuditViewService {

    private static final Pattern SHEET_BY = Pattern.compile(" sheet=(\\S+) by=");
    /** A name= or person= field: its value runs up to the next " key=" or the end of the line. */
    private static final Pattern NAMED = Pattern.compile("(?:^| )(?:name|person)=(.*?)(?= [A-Za-z][\\w-]*=|$)");

    private final Audit audit;

    public AuditViewService(Audit audit) {
        this.audit = audit;
    }

    /** The sheet's lines, newest first; only those about {@code name} when it is not blank. */
    public List<String> lines(String sheetId, String name) {
        String key = name == null || name.isBlank() ? null : Person.keyOf(name);
        List<String> out = new ArrayList<>();
        for (String line : audit.lines()) {
            Matcher m = SHEET_BY.matcher(line);
            if (!m.find() || !m.group(1).equals(sheetId)) {
                continue;
            }
            if (key != null && !about(line, key)) {
                continue;
            }
            out.add(line);
        }
        Collections.reverse(out);
        return out;
    }

    private static boolean about(String line, String key) {
        Matcher m = NAMED.matcher(line);
        while (m.find()) {
            if (Person.keyOf(m.group(1)).equals(key)) {
                return true;
            }
        }
        return false;
    }
}
