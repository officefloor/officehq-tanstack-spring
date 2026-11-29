package net.officefloor.hq.app.audit;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.people.Person;
import net.officefloor.hq.app.people.PersonRepository;
import net.officefloor.hq.app.settings.SheetParentRepository;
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
    private final PersonRepository people;
    private final SheetParentRepository parents;

    public AuditViewService(Audit audit, PersonRepository people, SheetParentRepository parents) {
        this.audit = audit;
        this.people = people;
        this.parents = parents;
    }

    /**
     * The sheet's lines, newest first. With a name (blank means none), only the lines about that person: those carrying
     * {@code name=} or {@code person=} that name, compared as names are (case and surrounding spaces ignored); the
     * matching lines of the sheet's descendants follow (sheets by id, each sheet's lines newest first); then, when
     * the person of that name here was transferred from another sheet, that sheet's lines about them follow, newest
     * first, as its file holds them.
     */
    public List<String> lines(String sheetId, String name) {
        String wanted = name == null ? "" : name.trim().toLowerCase(Locale.ROOT);
        List<String> out = linesOf(sheetId, wanted);
        if (!wanted.isEmpty()) {
            List<String> descendants = new ArrayList<>(parents.descendantsOf(sheetId));
            java.util.Collections.sort(descendants);
            for (String d : descendants) out.addAll(linesOf(d, wanted));
            String origin = people.findByName(sheetId, name.trim()).map(Person::getOriginSheet).orElse(null);
            if (origin != null && !origin.equals(sheetId) && !descendants.contains(origin)) out.addAll(linesOf(origin, wanted));
        }
        return out;
    }

    /** The sheet's lines, newest first; with {@code wanted} (a lower-cased name, blank: none) only those about them. */
    private List<String> linesOf(String sheetId, String wanted) {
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
