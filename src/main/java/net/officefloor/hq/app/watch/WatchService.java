package net.officefloor.hq.app.watch;

import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonNotFoundException;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Keeps who watches whom: each user starts or stops watching a person for themselves. When a
 * watched person's claim is settled, approved or re-settled, each watcher is notified (one NOTIFY
 * audit line each, in the order they started watching).
 */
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

    /** The ids of the people {@code user} watches on the sheet. */
    @Transactional(readOnly = true)
    public List<Long> watched(String sheetId, String user) {
        sheets.get(sheetId);
        return watches.findBySheetIdAndUserOrderByIdAsc(sheetId, user.strip()).stream()
                .map(Watch::getPersonId).toList();
    }

    /**
     * Starts ({@code on}) or stops watching the person as {@code user}. Asking for the state the
     * user is already in changes and records nothing.
     */
    @Transactional
    public void watch(String sheetId, String user, Long personId, boolean on) {
        sheets.lock(sheetId);
        sheets.requireNotArchived(sheetId);
        String by = user.strip();
        Person person = people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, personId));
        var existing = watches.findByPersonIdAndUser(personId, by);
        if (on == existing.isPresent()) {
            return;
        }
        if (on) {
            watches.saveAndFlush(new Watch(sheetId, personId, by));
        } else {
            watches.delete(existing.get());
            watches.flush();
        }
        audit.recordOnCommit((on ? "PERSON_WATCHED" : "PERSON_UNWATCHED") + " sheet=" + sheetId + " by=" + by
                + " name=" + person.getName());
    }

    /**
     * Records (on commit) one NOTIFY line per user watching the person, in the order they started
     * watching, for the claim numbered {@code number}. Call it after the claim's own line.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void notifyWatchers(String sheetId, String user, Person person, String number) {
        for (Watch w : watches.findByPersonIdOrderByIdAsc(person.getId())) {
            audit.recordOnCommit("NOTIFY sheet=" + sheetId + " by=" + user.strip() + " user=" + w.getUser()
                    + " person=" + person.getName() + " number=" + number);
        }
    }
}
