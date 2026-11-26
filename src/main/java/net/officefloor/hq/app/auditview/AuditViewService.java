package net.officefloor.hq.app.auditview;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.officefloor.hq.app.Audit;
import org.springframework.stereotype.Service;

/**
 * Reads a sheet's lines back from the audit file, as the file holds them. It is a view of the file,
 * never a second record: nothing is stored or written here.
 */
@Service
public class AuditViewService {

    /** A {@code name=} or {@code person=} field: its value runs to the next {@code key=} field or the end. */
    private static final Pattern PERSON_FIELD = Pattern.compile("(?:^|\\s)(?:name|person)=(.*?)(?=\\s[^\\s=]+=|$)");

    private final Audit audit;

    public AuditViewService(Audit audit) {
        this.audit = audit;
    }

    /**
     * The sheet's audit lines, newest first. A blank filter lists them all; otherwise only the lines
     * carrying {@code name=<filter>} or {@code person=<filter>}, names compared ignoring case and
     * surrounding spaces.
     */
    public List<String> lines(String sheetId, String filter) {
        String sheetField = "sheet=" + sheetId;
        String who = filter == null ? "" : normalise(filter);
        List<String> out = new ArrayList<>();
        for (String line : audit.lines()) {
            String[] parts = line.split(" ", 3);
            if (parts.length < 2 || !parts[1].equals(sheetField)) {
                continue;
            }
            if (!who.isEmpty() && !about(line, who)) {
                continue;
            }
            out.add(line);
        }
        Collections.reverse(out);
        return out;
    }

    private static boolean about(String line, String who) {
        Matcher m = PERSON_FIELD.matcher(line);
        while (m.find()) {
            if (normalise(m.group(1)).equals(who)) {
                return true;
            }
        }
        return false;
    }

    private static String normalise(String name) {
        return name.strip().toLowerCase(Locale.ROOT);
    }
}
