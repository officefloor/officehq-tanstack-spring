package net.officefloor.hq.app.audit;

import java.util.ArrayList;
import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The audit viewer's lines: the sheet's lines as the file holds them, newest first. Filtered by the
 * name of a person transferred in, the lines about them on the sheet they came from follow, newest
 * first and as that sheet's file holds them, up to their transfer here.
 */
@Service
public class AuditViewService {

    private final Audit audit;
    private final PersonRepository people;

    public AuditViewService(Audit audit, PersonRepository people) {
        this.audit = audit;
        this.people = people;
    }

    @Transactional(readOnly = true)
    public List<String> list(String sheetId, String person) {
        List<String> out = new ArrayList<>(audit.read(sheetId, person));
        if (person == null || person.isBlank()) {
            return out;
        }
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
