package net.officefloor.hq.app.auditview;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.math.RoundingMode;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.claims.Claim;
import net.officefloor.hq.app.claims.ClaimRepository;
import net.officefloor.hq.app.people.Person;
import net.officefloor.hq.app.people.PersonRepository;
import net.officefloor.hq.app.sheet.SheetParents;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Reads the sheet's lines back out of the audit file — it keeps no record of its own. A line is the
 * sheet's when it carries sheet=&lt;id&gt; by=...; one is about a person when it carries
 * name=&lt;the name&gt; or person=&lt;the name&gt;, names compared as people's names are.
 *
 * <p>Filtered by the name of a person who arrived by a transfer, the sheet's lines about them are
 * followed by the lines about them from the sheet they came from (up to the line recording that they
 * left it), newest first, each as the file holds it — and so on back, when they had arrived there by
 * a transfer too.
 *
 * <p>Filtered by a name, the sheet's own lines are followed by the matching lines of each of its
 * descendants (sheets by id, each newest first), before those from the sheet the person came from.
 */
@Service
public class AuditViewService {

    private static final Pattern SHEET_BY = Pattern.compile(" sheet=(\\S+) by=");
    /** A name= or person= field: its value runs up to the next " key=" or the end of the line. */
    private static final Pattern NAMED = Pattern.compile("(?:^| )(?:name|person)=(.*?)(?= [A-Za-z][\\w-]*=|$)");
    private static final Pattern TO = Pattern.compile(" to=(\\S+)");
    private static final Pattern FROM = Pattern.compile(" from=(\\S+)");
    private static final String TRANSFERRED = "PERSON_TRANSFERRED ";

    private static final Pattern NUMBER = Pattern.compile(" number=(\\S+)");
    private static final Pattern AMOUNT = Pattern.compile(" amount=(\\S+)");
    private static final Pattern DATE = Pattern.compile(" date=(\\S+)");

    private final Audit audit;
    private final PersonRepository people;
    private final SheetParents parents;
    private final ClaimRepository claims;

    public AuditViewService(Audit audit, PersonRepository people, SheetParents parents, ClaimRepository claims) {
        this.audit = audit;
        this.people = people;
        this.parents = parents;
        this.claims = claims;
    }

    /**
     * The claim's timeline: the sheet's lines about it, newest first, each as the file holds it. A
     * claim with a number has the lines carrying number=&lt;its number&gt;; one with no number has the
     * lines carrying no number that name its person, amount and date together. An unknown claim is 404.
     */
    @Transactional(readOnly = true)
    public List<String> claimLines(String sheetId, long claimId) {
        Claim claim = claims.findByIdAndSheetId(claimId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        String number = claim.getNumber();
        String key = people.findById(claim.getPersonId()).map(p -> Person.keyOf(p.getName())).orElse(null);
        String amount = claim.getAmount().setScale(2, RoundingMode.HALF_UP).toPlainString();
        String date = String.valueOf(claim.getDate());
        List<String> all = audit.lines();
        List<String> out = new ArrayList<>();
        for (int i = all.size() - 1; i >= 0; i--) {
            String line = all.get(i);
            if (!ofSheet(line, sheetId)) {
                continue;
            }
            String lineNumber = field(NUMBER, line);
            boolean ours = number != null
                    ? number.equals(lineNumber)
                    : lineNumber == null && key != null && about(line, key)
                            && amount.equals(field(AMOUNT, line)) && date.equals(field(DATE, line));
            if (ours) {
                out.add(line);
            }
        }
        return out;
    }

    /**
     * The sheet's lines, newest first; only those about {@code name} when it is not blank, followed
     * by those about them on the sheet's descendants (by sheet id) and then (for a transferred
     * person) by those about them from the sheet they came from.
     */
    @Transactional(readOnly = true)
    public List<String> lines(String sheetId, String name) {
        List<String> all = audit.lines();
        String key = name == null || name.isBlank() ? null : Person.keyOf(name);
        List<String> out = new ArrayList<>(newestFirst(all, sheetId, key, all.size()));
        if (key == null) {
            return out;
        }
        // the lines about them on the sheet's descendants: sheets by id, each newest first
        List<String> descendants = new ArrayList<>(parents.descendants(sheetId));
        descendants.sort(null);
        for (String child : descendants) {
            out.addAll(newestFirst(all, child, key, all.size()));
        }
        String origin = people.findBySheetIdAndNameKey(sheetId, key).map(Person::getOriginSheetId).orElse(null);
        Set<String> seen = new HashSet<>();
        seen.add(sheetId);
        String arrivedOn = sheetId;
        while (origin != null && seen.add(origin)) {
            // the origin's lines up to the one recording that they left it for the sheet they arrived on
            int end = all.size();
            for (int i = all.size() - 1; i >= 0; i--) {
                String line = all.get(i);
                if (line.startsWith(TRANSFERRED) && ofSheet(line, origin) && about(line, key)
                        && arrivedOn.equals(field(TO, line))) {
                    end = i + 1;
                    break;
                }
            }
            List<String> theirs = newestFirst(all, origin, key, end);
            out.addAll(theirs);
            // they may have arrived on the origin by a transfer too
            String next = null;
            for (String line : theirs) {
                if (line.startsWith(TRANSFERRED) && field(FROM, line) != null) {
                    next = field(FROM, line);
                    break;
                }
            }
            arrivedOn = origin;
            origin = next;
        }
        return out;
    }

    /** The sheet's lines among the first {@code end} of the file (about the name's key when not null), newest first. */
    private static List<String> newestFirst(List<String> all, String sheetId, String key, int end) {
        List<String> out = new ArrayList<>();
        for (int i = end - 1; i >= 0; i--) {
            String line = all.get(i);
            if (ofSheet(line, sheetId) && (key == null || about(line, key))) {
                out.add(line);
            }
        }
        return out;
    }

    private static boolean ofSheet(String line, String sheetId) {
        Matcher m = SHEET_BY.matcher(line);
        return m.find() && m.group(1).equals(sheetId);
    }

    private static String field(Pattern p, String line) {
        Matcher m = p.matcher(line);
        return m.find() ? m.group(1) : null;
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
