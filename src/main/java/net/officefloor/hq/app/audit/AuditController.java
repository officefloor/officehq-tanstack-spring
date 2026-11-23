package net.officefloor.hq.app.audit;

import java.util.ArrayList;
import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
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

    public AuditController(Audit audit, PersonRepository people) {
        this.audit = audit;
        this.people = people;
    }

    /**
     * The sheet's audit lines, newest first; with {@code name}, only those about that person. When
     * the sheet's person of that name was transferred in, the lines about them from the sheet they
     * came from follow (newest first, up to their transfer here), each as that sheet's file holds it.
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
        String origin = people.findBySheetIdAndNameIgnoreCase(sheet, wanted).map(Person::getOriginSheet).orElse(null);
        if (origin != null && !origin.equals(sheet)) {
            out.addAll(beforeTransfer(audit.lines(origin, wanted), origin, sheet));
        }
        return out;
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
