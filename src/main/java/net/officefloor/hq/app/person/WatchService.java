package net.officefloor.hq.app.person;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import net.officefloor.hq.app.Audit;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Users watching people: each user watches for themselves, and is notified of a watched person's settlements. */
@Service
public class WatchService {

    private final PersonRepository people;
    private final PersonWatchRepository watches;
    private final Audit audit;

    public WatchService(PersonRepository people, PersonWatchRepository watches, Audit audit) {
        this.people = people;
        this.watches = watches;
        this.audit = audit;
    }

    /** The ids of the people on the sheet the user watches. */
    @Transactional(readOnly = true)
    public Set<Long> watchedBy(String sheetId, String user) {
        List<Long> ids = people.findBySheetIdOrderByPositionAscIdAsc(sheetId).stream().map(Person::getId).toList();
        if (ids.isEmpty()) {
            return Set.of();
        }
        return watches.findByUserNameAndPersonIdIn(user, ids).stream().map(PersonWatch::getPersonId)
                .collect(Collectors.toSet());
    }

    /** Start (true) or stop (false) watching a person as the user; already so changes nothing. */
    @Transactional
    public boolean watch(String sheetId, Long personId, boolean on, String by) {
        Person person = people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        var existing = watches.findByPersonIdAndUserName(person.getId(), by);
        if (on && existing.isEmpty()) {
            watches.saveAndFlush(new PersonWatch(person.getId(), by));
            audit.change("PERSON_WATCHED", sheetId, by, "name", person.getName());
        } else if (!on && existing.isPresent()) {
            watches.delete(existing.get());
            watches.flush();
            audit.change("PERSON_UNWATCHED", sheetId, by, "name", person.getName());
        }
        return on;
    }

    /** Notify each user watching the person, in the order they started watching, of the claim's number. */
    public void notifyWatchers(String sheetId, String by, Person person, String number) {
        for (PersonWatch w : watches.findByPersonIdOrderByIdAsc(person.getId())) {
            audit.change("NOTIFY", sheetId, by, "user", w.getUserName(), "person", person.getName(), "number",
                    number);
        }
    }
}
