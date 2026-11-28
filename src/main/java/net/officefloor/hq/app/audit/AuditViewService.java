package net.officefloor.hq.app.audit;

import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimRepository;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.stereotype.Service;

/**
 * The audit viewer: reads the sheet's lines back from the audit file as it holds them (it keeps no
 * record of its own), newest first, optionally only those about one person — carrying name= or
 * person= that person's name, compared as names are (case and surrounding spaces ignored). When that
 * person was transferred here, the lines about them from the sheet they came from follow this
 * sheet's, newest first, each as that sheet's file holds it. Filtered by a name, the lines about
 * that person on the sheet's descendants come between the two: each sheet's newest first, the
 * sheets by id.
 */
@Service
public class AuditViewService {

    /** A name= or person= field: its value runs to the next " key=" field or the end of the line. */
    private static final Pattern PERSON_FIELD = Pattern.compile(" (?:name|person)=(.*?)(?= [A-Za-z][\\w-]*=|$)");

    private static final Pattern FIELD = Pattern.compile(" ([A-Za-z][\\w-]*)=(.*?)(?= [A-Za-z][\\w-]*=|$)");

    private final Audit audit;
    private final ClaimRepository claims;
    private final PersonRepository people;
    private final SheetService sheets;

    public AuditViewService(Audit audit, PersonRepository people, SheetService sheets,
            ClaimRepository claims) {
        this.audit = audit;
        this.claims = claims;
        this.people = people;
        this.sheets = sheets;
    }

    @Transactional(readOnly = true)
    public List<String> lines(String sheetId, String filter) {
        String name = filter == null ? "" : filter.trim();
        List<String> out = sheetLines(sheetId, name);
        if (!name.isEmpty()) {
            sheets.descendants(sheetId).stream().sorted()
                    .forEach(d -> out.addAll(sheetLines(d, name)));
            String origin = people.findBySheetIdAndNameIgnoreCase(sheetId, name)
                    .map(Person::getOriginSheet).orElse(null);
            if (origin != null && !origin.equals(sheetId)) {
                out.addAll(sheetLines(origin, name));
            }
        }
        return out;
    }

    /** One sheet's lines, newest first; with a name, only those about that person. */
    private List<String> sheetLines(String sheetId, String filter) {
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

    /**
     * The sheet's activity: for every user (by=) and every event in the sheet's audit lines, one line
     * "<user> <EVENT> <count>", sorted by user then event.
     */
    public List<String> activity(String sheetId) {
        java.util.TreeMap<String, java.util.TreeMap<String, Integer>> counts = new java.util.TreeMap<>();
        for (String line : sheetLines(sheetId, "")) {
            String event = line.split(" ", 2)[0];
            String by = fields(line).get("by");
            if (event.isEmpty() || by == null || by.isEmpty()) {
                continue;
            }
            counts.computeIfAbsent(by, k -> new java.util.TreeMap<>()).merge(event, 1, Integer::sum);
        }
        List<String> out = new ArrayList<>();
        counts.forEach((user, events) -> events.forEach((event, n) -> out.add(user + " " + event + " " + n)));
        return out;
    }

    /**
     * A claim's timeline: the sheet's lines about it, newest first, as the file holds them. A claim
     * with a number has the lines carrying number=<its number>; one with none has the lines naming
     * its person, amount and date together that carry no number (those are about a numbered claim).
     */
    @Transactional(readOnly = true)
    public List<String> claimTimeline(String sheetId, Long claimId) {
        Claim claim = claims.findByIdAndSheetId(claimId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        String number = claim.getNumber();
        String person = people.findById(claim.getPersonId()).map(Person::getName).orElse(null);
        String amount = claim.getAmount() == null ? null
                : claim.getAmount().setScale(2, RoundingMode.HALF_UP).toPlainString();
        String date = claim.getDate() == null ? null : claim.getDate().toString();
        List<String> out = new ArrayList<>();
        for (String line : sheetLines(sheetId, "")) {
            Map<String, String> fields = fields(line);
            if (number != null && !number.isBlank()) {
                if (number.equals(fields.get("number"))) {
                    out.add(line);
                }
            } else if (!fields.containsKey("number") && person != null
                    && person.equals(fields.get("person")) && amount != null
                    && amount.equals(fields.get("amount")) && date != null && date.equals(fields.get("date"))) {
                out.add(line);
            }
        }
        return out;
    }

    /** A line's key=value fields after its event name; a value runs to the next " key=" field or the end. */
    private static Map<String, String> fields(String line) {
        Map<String, String> out = new HashMap<>();
        Matcher m = FIELD.matcher(line);
        while (m.find()) {
            out.putIfAbsent(m.group(1), m.group(2).trim());
        }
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
