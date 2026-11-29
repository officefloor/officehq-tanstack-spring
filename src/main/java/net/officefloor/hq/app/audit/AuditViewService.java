package net.officefloor.hq.app.audit;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import java.math.RoundingMode;
import java.util.Optional;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.claims.Claim;
import net.officefloor.hq.app.claims.ClaimRepository;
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
    private final ClaimRepository claims;

    public AuditViewService(Audit audit, PersonRepository people, SheetParentRepository parents, ClaimRepository claims) {
        this.audit = audit;
        this.people = people;
        this.parents = parents;
        this.claims = claims;
    }

    /**
     * A claim's timeline: the sheet's lines about it, newest first, as the file holds them (empty when the sheet has no
     * such claim). For a numbered claim, the lines carrying {@code number=} its number; for a claim with no number, the
     * lines carrying no number that name its person, amount and date together.
     */
    public Optional<List<String>> claimTimeline(String sheetId, long claimId) {
        Optional<Claim> found = claims.findByIdAndSheetId(claimId, sheetId);
        if (found.isEmpty()) return Optional.empty();
        Claim c = found.get();
        String number = c.getNumber();
        String person = people.findByIdAndSheetId(c.getPersonId(), sheetId).map(Person::getName).orElse(null);
        String amount = "amount=" + c.getAmount().setScale(2, RoundingMode.UNNECESSARY).toPlainString();
        String date = "date=" + c.getDate();
        List<String> out = new ArrayList<>();
        for (String line : audit.lines()) {
            String[] fields = FIELD.split(line);
            if (fields.length < 2 || !fields[1].equals("sheet=" + sheetId)) continue;
            boolean about;
            if (number != null) {
                about = has(fields, "number=" + number);
            } else {
                about = person != null && !hasKey(fields, "number=")
                        && has(fields, "person=" + person) && has(fields, amount) && has(fields, date);
            }
            if (about) out.add(line);
        }
        java.util.Collections.reverse(out);
        return Optional.of(out);
    }

    private static boolean has(String[] fields, String field) {
        for (int i = 2; i < fields.length; i++) if (fields[i].equals(field)) return true;
        return false;
    }

    private static boolean hasKey(String[] fields, String key) {
        for (int i = 2; i < fields.length; i++) if (fields[i].startsWith(key)) return true;
        return false;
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

    /**
     * The sheet's activity: for every user and every event in the sheet's lines, one line {@code <user> <EVENT> <count>},
     * sorted by user then event.
     */
    public List<String> activity(String sheetId) {
        java.util.SortedMap<String, java.util.SortedMap<String, Integer>> counts = new java.util.TreeMap<>();
        for (String line : audit.lines()) {
            String[] fields = FIELD.split(line);
            if (fields.length < 3 || !fields[1].equals("sheet=" + sheetId) || !fields[2].startsWith("by=")) continue;
            String user = fields[2].substring(3);
            counts.computeIfAbsent(user, u -> new java.util.TreeMap<>()).merge(fields[0], 1, Integer::sum);
        }
        List<String> out = new ArrayList<>();
        counts.forEach((user, events) -> events.forEach((event, n) -> out.add(user + " " + event + " " + n)));
        return out;
    }
}
