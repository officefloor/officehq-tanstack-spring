package net.officefloor.hq.app.audit;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Set;
import java.util.TreeSet;
import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.sheet.SheetRepository;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The audit viewer: reads the sheet's lines from the audit file (it keeps no record of its own). */
@RestController
@RequestMapping("/api/sheets/{sheetId}")
public class AuditController {

    private final Audit audit;
    private final PersonRepository people;
    private final SheetRepository sheets;

    public AuditController(Audit audit, PersonRepository people, SheetRepository sheets) {
        this.audit = audit;
        this.people = people;
        this.sheets = sheets;
    }

    /**
     * The sheet's audit lines, newest first; with {@code name}, only those about that person. When
     * the sheet's person of that name was transferred in, the lines about them from the sheet they
     * came from follow (newest first, up to their transfer here), each as that sheet's file holds it.
     * With {@code name}, the lines about them from each of the sheet's descendants (its children,
     * their children and so on) come between: each sheet's lines newest first, the sheets by id.
     */
    @GetMapping("/audit")
    @Transactional(readOnly = true)
    public List<String> lines(@PathVariable String sheetId,
            @RequestParam(name = "name", required = false, defaultValue = "") String name) {
        String sheet = sheetId.trim();
        List<String> out = new ArrayList<>(audit.lines(sheet, name));
        String wanted = name == null ? "" : name.trim();
        if (wanted.isEmpty()) {
            return out;
        }
        for (String descendant : descendants(sheet)) {
            out.addAll(audit.lines(descendant, wanted));
        }
        String origin = people.findBySheetIdAndNameIgnoreCase(sheet, wanted).map(Person::getOriginSheet).orElse(null);
        if (origin != null && !origin.equals(sheet)) {
            out.addAll(beforeTransfer(audit.lines(origin, wanted), origin, sheet));
        }
        return out;
    }

    /** Every sheet below {@code sheet} in the parent tree, by id (never the sheet itself). */
    private Set<String> descendants(String sheet) {
        Set<String> found = new TreeSet<>();
        Deque<String> queue = new ArrayDeque<>(List.of(sheet));
        while (!queue.isEmpty()) {
            for (String child : sheets.findIdsByParentId(queue.poll())) {
                if (!child.equals(sheet) && found.add(child)) {
                    queue.add(child);
                }
            }
        }
        return found;
    }

    /** The origin's lines (newest first) from its latest transfer to {@code sheet} on; all when there is none. */
    private static List<String> beforeTransfer(List<String> lines, String origin, String sheet) {
        String start = "PERSON_TRANSFERRED sheet=" + origin + " ";
        String to = " to=" + sheet;
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            int at = line.indexOf(to);
            if (line.startsWith(start) && at >= 0
                    && (at + to.length() == line.length() || line.charAt(at + to.length()) == ' ')) {
                return lines.subList(i, lines.size());
            }
        }
        return lines;
    }
}
