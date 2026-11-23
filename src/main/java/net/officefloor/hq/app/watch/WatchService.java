package net.officefloor.hq.app.watch;

import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** The people each user watches on a sheet, and the notices sent to watchers. */
@Service
public class WatchService {

    private final WatchRepository watches;
    private final PersonRepository people;
    private final Audit audit;
    private final SheetService sheets;

    public WatchService(WatchRepository watches, PersonRepository people, Audit audit, SheetService sheets) {
        this.watches = watches;
        this.people = people;
        this.audit = audit;
        this.sheets = sheets;
    }

    /** The ids of the people the user watches on the sheet. */
    @Transactional(readOnly = true)
    public List<Long> watchedBy(String sheetId, String user) {
        return watches.findBySheetIdAndUserNameOrderByIdAsc(sheetId, user).stream().map(Watch::getPersonId).toList();
    }

    /** Start ({@code on}) or stop watching a person as the user. Starting to watch a person already
     *  watched, or stopping watching one not watched, is refused. Watching is the user's own but
     *  is stored with the sheet, so like any change it is refused to a viewer and on an archived sheet. */
    @Transactional
    public boolean set(String sheetId, String user, long personId, boolean on) {
        sheets.requireWriter(sheetId, user);
        Person person = people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        var existing = watches.findByPersonIdAndUserName(person.getId(), user);
        if (on == existing.isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    on ? "You already watch that person" : "You do not watch that person");
        }
        if (on) {
            watches.saveAndFlush(new Watch(sheetId, person.getId(), user));
        } else {
            watches.delete(existing.get());
            watches.flush();
        }
        audit.recordOnCommit((on ? "PERSON_WATCHED" : "PERSON_UNWATCHED") + " sheet=" + sheetId + " by=" + user
                + " name=" + person.getName());
        return on;
    }

    /** Tell each of the person's watchers, in the order they started watching, that the claim
     *  numbered {@code number} was settled, approved or re-settled: one NOTIFY line each. */
    public void notifyWatchers(String sheetId, String user, Person person, String number) {
        for (Watch w : watches.findByPersonIdOrderByIdAsc(person.getId())) {
            audit.recordOnCommit("NOTIFY sheet=" + sheetId + " by=" + user + " user=" + w.getUserName()
                    + " person=" + person.getName() + " number=" + number);
        }
    }
}
