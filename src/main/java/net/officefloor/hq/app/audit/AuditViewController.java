package net.officefloor.hq.app.audit;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.TreeMap;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimRepository;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * The audit viewer: a sheet's audit lines read back from the audit file (not a second record),
 * newest first, optionally only those about one person.
 */
@RestController
@RequestMapping("/api/sheets/{sheetId}")
@Validated
public class AuditViewController {

    private final Audit audit;
    private final PersonRepository people;
    private final SheetService sheets;
    private final ClaimRepository claims;

    public AuditViewController(Audit audit, PersonRepository people, SheetService sheets, ClaimRepository claims) {
        this.audit = audit;
        this.people = people;
        this.sheets = sheets;
        this.claims = claims;
    }

    /**
     * A claim's timeline: the sheet's audit lines about it, newest first, each as the file holds it.
     * A numbered claim's lines are those carrying number=&lt;its number&gt;, and (for every claim)
     * the lines without a number naming its person, amount and date together
     * (person=&lt;name&gt; amount=&lt;amount&gt; date=&lt;date&gt;). An unknown claim is 404.
     */
    @GetMapping("/claims/{id}/timeline")
    public List<String> timeline(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @PathVariable long id) {
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
        String number = claim.getNumber();
        boolean numbered = number != null && !number.isBlank();
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        String naming = " person=" + person.getName() + " amount=" + claim.getAmount().toPlainString()
                + " date=" + claim.getDate();
        List<String> out = new ArrayList<>();
        for (String line : audit.linesOf(sheetId)) {
            List<String> words = List.of(line.split(" "));
            // a claim is numbered only once settled: its lines before then carry no number
            boolean about = (numbered && words.contains("number=" + number))
                    || (words.stream().noneMatch(w -> w.startsWith("number=")) && (line + " ").contains(naming + " "));
            if (about) {
                out.add(line);
            }
        }
        Collections.reverse(out);
        return out;
    }

    /**
     * The sheet's audit lines, newest first. With a name, only the lines carrying name=&lt;name&gt; or
     * person=&lt;name&gt;, compared as names are (case and surrounding spaces ignored), followed by the
     * matching lines of each of the sheet's descendants (sheets by id, each sheet's lines newest first),
     * then, when the name is that of a person transferred here, by the lines about them from the sheet
     * they came from (up to their transfer here), newest first, each as that sheet's file holds it.
     */
    @GetMapping("/audit")
    public List<String> lines(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @RequestParam(name = "name", defaultValue = "") String name) {
        String wanted = name.trim().toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (String line : audit.linesOf(sheetId)) {
            if (wanted.isEmpty() || isAbout(line, wanted)) {
                out.add(line);
            }
        }
        Collections.reverse(out);
        if (!wanted.isEmpty()) {
            List<String> descendants = new ArrayList<>(sheets.descendants(sheetId));
            descendants.sort(null);
            for (String descendant : descendants) {
                List<String> theirs = new ArrayList<>();
                for (String line : audit.linesOf(descendant)) {
                    if (isAbout(line, wanted)) {
                        theirs.add(line);
                    }
                }
                Collections.reverse(theirs);
                out.addAll(theirs);
            }
            people.findBySheetIdAndNameKey(sheetId, Person.keyOf(name))
                    .map(Person::getOriginSheetId)
                    .ifPresent(origin -> out.addAll(linesFromOrigin(origin, sheetId, wanted)));
        }
        return out;
    }

    /**
     * The sheet's activity: for every user (by=) and every event in the sheet's audit lines, one line
     * "&lt;user&gt; &lt;EVENT&gt; &lt;count&gt;", sorted by user then event.
     */
    @GetMapping("/activity")
    public List<String> activity(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId) {
        TreeMap<String, TreeMap<String, Integer>> counts = new TreeMap<>();
        for (String line : audit.linesOf(sheetId)) {
            String[] words = line.split(" ");
            String user = null;
            for (int i = 2; i < words.length; i++) {
                if (words[i].startsWith("by=")) {
                    user = words[i].substring(3);
                    break;
                }
            }
            if (user == null || words[0].isEmpty()) {
                continue;
            }
            counts.computeIfAbsent(user, u -> new TreeMap<>()).merge(words[0], 1, Integer::sum);
        }
        List<String> out = new ArrayList<>();
        counts.forEach((user, events) -> events.forEach((event, n) -> out.add(user + " " + event + " " + n)));
        return out;
    }

    /** The origin sheet's lines about the person, newest first, from their transfer to this sheet back. */
    private List<String> linesFromOrigin(String origin, String sheetId, String wanted) {
        List<String> about = new ArrayList<>();
        for (String line : audit.linesOf(origin)) {
            if (isAbout(line, wanted)) {
                about.add(line);
            }
        }
        int end = about.size();
        for (int i = about.size() - 1; i >= 0; i--) {
            String line = about.get(i);
            if (line.startsWith("PERSON_TRANSFERRED ") && List.of(line.split(" ")).contains("to=" + sheetId)) {
                end = i + 1;
                break;
            }
        }
        List<String> out = new ArrayList<>(about.subList(0, end));
        Collections.reverse(out);
        return out;
    }

    /** Whether a name= or person= field of the line holds the name. A field's value runs on over
     *  following words that are not fields themselves (key=value), so a name with spaces matches. */
    private static boolean isAbout(String line, String wanted) {
        String[] words = line.split(" ");
        for (int i = 2; i < words.length; i++) {
            String w = words[i];
            String value;
            if (w.startsWith("name=")) {
                value = w.substring(5);
            } else if (w.startsWith("person=")) {
                value = w.substring(7);
            } else {
                continue;
            }
            if (value.trim().toLowerCase(Locale.ROOT).equals(wanted)) {
                return true;
            }
            StringBuilder longer = new StringBuilder(value);
            for (int j = i + 1; j < words.length && !words[j].contains("="); j++) {
                longer.append(' ').append(words[j]);
                if (longer.toString().trim().toLowerCase(Locale.ROOT).equals(wanted)) {
                    return true;
                }
            }
        }
        return false;
    }
}
