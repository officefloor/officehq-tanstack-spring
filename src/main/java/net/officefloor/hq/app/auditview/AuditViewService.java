package net.officefloor.hq.app.auditview;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimRepository;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.sheet.SheetParentRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Reads a sheet's lines back from the audit file, as the file holds them. It is a view of the file,
 * never a second record: nothing is stored or written here.
 */
@Service
public class AuditViewService {

    /** A {@code name=} or {@code person=} field: its value runs to the next {@code key=} field or the end. */
    private static final Pattern PERSON_FIELD = Pattern.compile("(?:^|\\s)(?:name|person)=(.*?)(?=\\s[^\\s=]+=|$)");

    private static final String TRANSFERRED = "PERSON_TRANSFERRED";

    private final Audit audit;
    private final PersonRepository people;
    private final SheetParentRepository parents;
    private final ClaimRepository claims;

    public AuditViewService(Audit audit, PersonRepository people, SheetParentRepository parents,
            ClaimRepository claims) {
        this.audit = audit;
        this.people = people;
        this.parents = parents;
        this.claims = claims;
    }

    /**
     * The sheet's activity read from the audit file: for every user and every event among the sheet's
     * lines, one line {@code <user> <EVENT> <count>}, sorted by user then event.
     */
    public List<String> activity(String sheetId) {
        java.util.TreeMap<String, java.util.TreeMap<String, Integer>> counts = new java.util.TreeMap<>();
        for (String line : audit.lines()) {
            if (!onSheet(line, sheetId)) {
                continue;
            }
            String[] parts = line.split(" ", 4);
            if (parts.length < 3 || !parts[2].startsWith("by=")) {
                continue;
            }
            String user = parts[2].substring(3);
            counts.computeIfAbsent(user, u -> new java.util.TreeMap<>()).merge(parts[0], 1, Integer::sum);
        }
        List<String> out = new ArrayList<>();
        counts.forEach((user, events) -> events.forEach((event, n) -> out.add(user + " " + event + " " + n)));
        return out;
    }

    /**
     * A claim's timeline: the sheet's audit lines about it, newest first, as the file holds them. For a
     * numbered claim, the lines carrying {@code number=<its number>}; for a claim with no number, the
     * lines (carrying no number) naming its person, amount and date together.
     */
    @Transactional(readOnly = true)
    public List<String> claimTimeline(String sheetId, Long claimId) {
        Claim claim = claims.findByIdAndSheetId(claimId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        String number = claim.getNumber();
        String person = people.findByIdAndSheetId(claim.getPersonId(), sheetId).map(Person::getName).orElse(null);
        String amount = claim.getAmount().setScale(2).toPlainString();
        String date = String.valueOf(claim.getDate());
        List<String> all = audit.lines();
        List<String> out = new ArrayList<>();
        for (int i = all.size() - 1; i >= 0; i--) {
            String line = all.get(i);
            if (!onSheet(line, sheetId)) {
                continue;
            }
            String lineNumber = field(line, "number");
            boolean about = number != null && !number.isBlank()
                    ? number.equals(lineNumber)
                    : lineNumber == null && person != null && person.equals(field(line, "person"))
                            && amount.equals(field(line, "amount")) && date.equals(field(line, "date"));
            if (about) {
                out.add(line);
            }
        }
        return out;
    }

    /**
     * The sheet's audit lines, newest first. A blank filter lists them all; otherwise only the lines
     * carrying {@code name=<filter>} or {@code person=<filter>}, names compared ignoring case and
     * surrounding spaces. A filtered list then carries the lines about them from each of the sheet's
     * descendants (each sheet's lines newest first, sheets in order of id). When the filter names a person of this sheet who was transferred here, the
     * lines about them from the sheet they came from follow (newest first, up to their transfer here),
     * and so on back through each sheet they were transferred from before.
     */
    @Transactional(readOnly = true)
    public List<String> lines(String sheetId, String filter) {
        String who = filter == null ? "" : normalise(filter);
        List<String> all = audit.lines();
        List<String> out = new ArrayList<>(segment(all, sheetId, who, all.size() - 1));
        if (who.isEmpty()) {
            return out;
        }
        parents.descendants(sheetId).stream().sorted()
                .forEach(d -> out.addAll(segment(all, d, who, all.size() - 1)));
        String origin = people.findBySheetIdAndNameIgnoreCase(sheetId, filter.strip()).stream()
                .map(Person::getOriginSheet).filter(o -> o != null && !o.isBlank()).findFirst().orElse(null);
        String into = sheetId;
        int before = all.size() - 1;
        while (origin != null) {
            // Their history on the origin ends with the latest transfer of them from there to here.
            int cut = -1;
            for (int i = before; i >= 0; i--) {
                String line = all.get(i);
                if (isTransfer(line, origin, who) && into.equals(field(line, "to"))) {
                    cut = i;
                    break;
                }
            }
            if (cut < 0) {
                break;
            }
            out.addAll(segment(all, origin, who, cut));
            // Follow them back to the sheet they came to the origin from, if they were transferred there.
            String from = null;
            for (int i = cut; i >= 0; i--) {
                String line = all.get(i);
                if (isTransfer(line, origin, who) && field(line, "from") != null) {
                    from = field(line, "from");
                    before = i;
                    break;
                }
            }
            into = origin;
            origin = from;
        }
        return out;
    }

    /** The sheet's lines (about {@code who}, unless blank) at or before index {@code last}, newest first. */
    private static List<String> segment(List<String> all, String sheetId, String who, int last) {
        List<String> out = new ArrayList<>();
        for (int i = last; i >= 0; i--) {
            String line = all.get(i);
            if (onSheet(line, sheetId) && (who.isEmpty() || about(line, who))) {
                out.add(line);
            }
        }
        return out;
    }

    private static boolean onSheet(String line, String sheetId) {
        String[] parts = line.split(" ", 3);
        return parts.length >= 2 && parts[1].equals("sheet=" + sheetId);
    }

    private static boolean isTransfer(String line, String sheetId, String who) {
        return line.startsWith(TRANSFERRED + " ") && onSheet(line, sheetId) && about(line, who);
    }

    /** The value of the line's {@code key=} field, or null when it has none. */
    private static String field(String line, String key) {
        Matcher m = Pattern.compile("(?:^|\\s)" + Pattern.quote(key) + "=(.*?)(?=\\s[^\\s=]+=|$)").matcher(line);
        return m.find() ? m.group(1) : null;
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
