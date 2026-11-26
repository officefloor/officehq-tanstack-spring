package net.officefloor.hq.app.audit;

import java.util.ArrayList;
import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimNotFoundException;
import net.officefloor.hq.app.claim.ClaimRepository;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The audit viewer's lines: the sheet's lines as the file holds them, newest first. Filtered by the
 * name, the matching lines of the sheet's descendants follow (each sheet's lines newest first, the
 * sheets in id order); then, for a person transferred in, the lines about them on the sheet they
 * came from, newest first and as that sheet's file holds them, up to their transfer here.
 */
@Service
public class AuditViewService {

    private final Audit audit;
    private final PersonRepository people;
    private final SheetService sheets;
    private final ClaimRepository claims;

    public AuditViewService(Audit audit, PersonRepository people, SheetService sheets, ClaimRepository claims) {
        this.claims = claims;
        this.audit = audit;
        this.people = people;
        this.sheets = sheets;
    }

    /** The claim's timeline: the audit lines about it, newest first, as the file holds them. */
    @Transactional(readOnly = true)
    public List<String> claimTimeline(String sheetId, Long claimId) {
        Claim claim = claims.findByIdAndSheetId(claimId, sheetId)
                .orElseThrow(() -> new ClaimNotFoundException(sheetId, claimId));
        String name = people.findByIdAndSheetId(claim.getPersonId(), sheetId).map(Person::getName).orElse("");
        return audit.claimTimeline(sheetId, claim.getNumber(), name,
                claim.getAmount().toPlainString(), String.valueOf(claim.getDate()));
    }

    /**
     * The sheet's activity: for every user and every event in its audit lines, one line
     * {@code <user> <EVENT> <count>}, sorted by user then event. Reading writes nothing.
     */
    public List<String> activity(String sheetId) {
        java.util.TreeMap<String, java.util.TreeMap<String, Integer>> counts = new java.util.TreeMap<>();
        for (String line : audit.read(sheetId, null)) {
            String[] parts = line.split(" ");
            if (parts.length < 3 || !parts[2].startsWith("by=")) {
                continue;
            }
            counts.computeIfAbsent(parts[2].substring(3), u -> new java.util.TreeMap<>())
                    .merge(parts[0], 1, Integer::sum);
        }
        List<String> out = new ArrayList<>();
        counts.forEach((user, events) -> events.forEach((event, n) -> out.add(user + " " + event + " " + n)));
        return out;
    }

    @Transactional(readOnly = true)
    public List<String> list(String sheetId, String person) {
        List<String> out = new ArrayList<>(audit.read(sheetId, person));
        if (person == null || person.isBlank()) {
            return out;
        }
        sheets.descendants(sheetId).stream().sorted()
                .forEach(child -> out.addAll(audit.read(child, person)));
        Person here = people.findBySheetIdAndNameIgnoreCase(sheetId, person.strip()).stream()
                .filter(p -> p.getOriginSheetId() != null).findFirst().orElse(null);
        if (here == null) {
            return out;
        }
        String origin = here.getOriginSheetId();
        List<String> there = audit.read(origin, here.getName());
        // Newest first: start at their (latest) transfer here, leaving out what the other sheet did since.
        String left = "PERSON_TRANSFERRED sheet=" + origin + " ";
        String toHere = " name=" + here.getName() + " to=" + sheetId;
        int start = 0;
        for (int i = 0; i < there.size(); i++) {
            String line = there.get(i);
            if (line.startsWith(left) && (line.endsWith(toHere) || line.contains(toHere + " "))) {
                start = i;
                break;
            }
        }
        out.addAll(there.subList(start, there.size()));
        return out;
    }
}
