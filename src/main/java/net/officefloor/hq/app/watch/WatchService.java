package net.officefloor.hq.app.watch;

import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonNotFoundException;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Watches: each signed-in user may watch people on a sheet. Starting or stopping writes
 * PERSON_WATCHED or PERSON_UNWATCHED; when a watched person's claim is settled, approved or
 * re-settled, one NOTIFY line is written per watcher, in the order they started watching.
 */
@Service
public class WatchService {

    private final PersonWatchRepository watches;
    private final PersonRepository people;
    private final SheetService sheets;
    private final Audit audit;

    public WatchService(PersonWatchRepository watches, PersonRepository people, SheetService sheets, Audit audit) {
        this.watches = watches;
        this.people = people;
        this.sheets = sheets;
        this.audit = audit;
    }

    /** The ids of the people the user watches on the sheet. */
    @Transactional(readOnly = true)
    public List<Long> watched(String sheet, String user) {
        sheets.today(sheet); // refuses an unknown sheet
        return watches.findBySheetIdAndUserNameOrderByIdAsc(sheet, user.strip()).stream()
                .map(PersonWatch::getPersonId).toList();
    }

    /**
     * Starts ({@code on}) or stops the user watching the person. Asking for the state the user is
     * already in changes and writes nothing.
     */
    @Transactional
    public boolean watch(String sheet, String user, Long personId, boolean on) {
        sheets.lock(sheet);
        Person person = people.findByIdAndSheetId(personId, sheet)
                .orElseThrow(() -> new PersonNotFoundException(sheet, personId));
        String name = user.strip();
        var existing = watches.findByPersonIdAndUserName(personId, name);
        if (on && existing.isEmpty()) {
            watches.saveAndFlush(new PersonWatch(sheet, personId, name));
            audit.recordOnCommit("PERSON_WATCHED sheet=" + sheet + " by=" + name + " name=" + person.getName());
        } else if (!on && existing.isPresent()) {
            watches.delete(existing.get());
            watches.flush();
            audit.recordOnCommit("PERSON_UNWATCHED sheet=" + sheet + " by=" + name + " name=" + person.getName());
        }
        return on;
    }

    /** Writes one NOTIFY line per watcher of the person, in the order they started watching. */
    @Transactional
    public void notifyWatchers(String sheet, String user, Person person, String number) {
        for (PersonWatch w : watches.findByPersonIdOrderByIdAsc(person.getId())) {
            audit.recordOnCommit("NOTIFY sheet=" + sheet + " by=" + user.strip() + " user=" + w.getUserName()
                    + " person=" + person.getName() + " number=" + number);
        }
    }
}
