package net.officefloor.hq.app.audit;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import net.officefloor.hq.app.Audit;
import org.springframework.stereotype.Service;

/**
 * The audit viewer: reads the sheet's lines back from the audit file exactly as it holds them, newest first. It keeps no
 * record of its own.
 */
@Service
public class AuditViewService {

    /** Where a field starts: a space, then a key and '='. */
    private static final Pattern FIELD = Pattern.compile(" (?=[A-Za-z][A-Za-z0-9_-]*=)");

    private final Audit audit;

    public AuditViewService(Audit audit) {
        this.audit = audit;
    }

    /**
     * The sheet's lines, newest first. With a name (blank means none), only the lines about that person: those carrying
     * {@code name=} or {@code person=} that name, compared as names are (case and surrounding spaces ignored).
     */
    public List<String> lines(String sheetId, String name) {
        String wanted = name == null ? "" : name.trim().toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (String line : audit.lines()) {
            String[] fields = FIELD.split(line);
            if (fields.length < 2 || !fields[1].equals("sheet=" + sheetId)) continue;
            if (!wanted.isEmpty() && !isAbout(fields, wanted)) continue;
            out.add(line);
        }
        java.util.Collections.reverse(out);
        return out;
    }

    private static boolean isAbout(String[] fields, String wanted) {
        for (int i = 2; i < fields.length; i++) {
            String f = fields[i];
            String value;
            if (f.startsWith("name=")) value = f.substring(5);
            else if (f.startsWith("person=")) value = f.substring(7);
            else continue;
            if (value.trim().toLowerCase(Locale.ROOT).equals(wanted)) return true;
        }
        return false;
    }
}
