package net.officefloor.hq.app.audit;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.officefloor.hq.app.Audit;
import org.springframework.stereotype.Service;

/**
 * The audit viewer: reads the sheet's lines back from the audit file as it holds them (it keeps no
 * record of its own), newest first, optionally only those about one person — carrying name= or
 * person= that person's name, compared as names are (case and surrounding spaces ignored).
 */
@Service
public class AuditViewService {

    /** A name= or person= field: its value runs to the next " key=" field or the end of the line. */
    private static final Pattern PERSON_FIELD = Pattern.compile(" (?:name|person)=(.*?)(?= [A-Za-z][\\w-]*=|$)");

    private final Audit audit;

    public AuditViewService(Audit audit) {
        this.audit = audit;
    }

    public List<String> lines(String sheetId, String filter) {
        String sheetField = "sheet=" + sheetId;
        String name = filter == null ? "" : filter.trim().toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (String line : audit.lines()) {
            String[] tokens = line.split(" ", 3);
            if (tokens.length < 2 || !tokens[1].equals(sheetField)) {
                continue;
            }
            if (!name.isEmpty() && !about(line, name)) {
                continue;
            }
            out.add(line);
        }
        java.util.Collections.reverse(out);
        return out;
    }

    private static boolean about(String line, String name) {
        Matcher m = PERSON_FIELD.matcher(line);
        while (m.find()) {
            if (m.group(1).trim().toLowerCase(Locale.ROOT).equals(name)) {
                return true;
            }
        }
        return false;
    }
}
