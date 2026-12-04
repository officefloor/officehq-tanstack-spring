package net.officefloor.hq.app.watch;

import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** The people each user watches, and the notices their watchers get. */
@Service
public class WatchService {

    private final WatchRepository watches;
    private final PersonRepository people;
    private final SheetService sheets;
    private final Audit audit;

    public WatchService(WatchRepository watches, PersonRepository people, SheetService sheets, Audit audit) {
        this.watches = watches;
        this.people = people;
        this.sheets = sheets;
        this.audit = audit;
    }

    /** The ids of the people the user watches on the sheet. */
    @Transactional
    public List<Long> watched(String sheetId, String user) {
        sheets.load(sheetId, user);
        return watches.findBySheetIdAndUserNameOrderByIdAsc(sheetId, user).stream()
                .map(Watch::getPersonId)
                .toList();
    }

    /**
     * Start (true) or stop (false) watching the person as the user. Asking for what already holds
     * changes nothing and writes nothing. 404 when the person is not on the sheet.
     */
    @Transactional
    public boolean watch(String sheetId, String user, long personId, boolean on) {
        sheets.load(sheetId, user);
        Person person = people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        var existing = watches.findByPersonIdAndUserName(person.getId(), user);
        if (on && existing.isEmpty()) {
            try {
                watches.saveAndFlush(new Watch(sheetId, person.getId(), user));
            } catch (DataIntegrityViolationException e) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Already watching that person");
            }
            audit.change("PERSON_WATCHED", sheetId, user, "name=" + person.getName());
        } else if (!on && existing.isPresent()) {
            watches.delete(existing.get());
            watches.flush();
            audit.change("PERSON_UNWATCHED", sheetId, user, "name=" + person.getName());
        }
        return on;
    }

    /** Tell each user watching the person, in the order they started watching, about the claim. */
    public void notifyWatchers(String sheetId, String user, Person person, String number) {
        for (Watch w : watches.findByPersonIdOrderByIdAsc(person.getId())) {
            audit.change("NOTIFY", sheetId, user, "user=" + w.getUserName(), "person=" + person.getName(),
                    "number=" + number);
        }
    }
}
