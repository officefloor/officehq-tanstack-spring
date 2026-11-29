package net.officefloor.hq.app.people;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import net.officefloor.hq.app.rollup.Rollup;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class PersonService {

    private final PersonRepository people;
    private final SheetService sheets;
    private final Rollup rollup;
    private final PersonPatronRepository patrons;
    private final PersonWatchRepository watches;
    private final PersonAliasRepository aliases;
    private final ApplicationEventPublisher events;

    public PersonService(PersonRepository people, PersonPatronRepository patrons, PersonWatchRepository watches,
                         PersonAliasRepository aliases, SheetService sheets, Rollup rollup,
                         ApplicationEventPublisher events) {
        this.aliases = aliases;
        this.watches = watches;
        this.people = people;
        this.patrons = patrons;
        this.sheets = sheets;
        this.rollup = rollup;
        this.events = events;
    }

    /** The sheet's people in the order they were added. */
    @Transactional(readOnly = true)
    public List<Person> list(String sheetId) {
        return people.findBySheetIdOrderByIdAsc(sheetId);
    }

    /** Every alias on the sheet, in the order they were added. */
    @Transactional(readOnly = true)
    public List<PersonAlias> aliases(String sheetId) {
        return aliases.findBySheetIdOrderByIdAsc(sheetId);
    }

    /** The person on the sheet with this name or alias (trimmed), ignoring case. */
    @Transactional(readOnly = true)
    public java.util.Optional<Person> findByNameOrAlias(String sheetId, String name) {
        String trimmed = name.trim();
        return people.findByName(sheetId, trimmed).or(() -> aliases.findByAlias(sheetId, trimmed)
                .flatMap(a -> people.findByIdAndSheetId(a.getPersonId(), sheetId)));
    }

    /** Give the person an alias (trimmed); refused when blank, or when it equals, ignoring case, any name or alias
     *  on the sheet. */
    @Transactional
    public Person addAlias(String sheetId, String user, long id, String alias) {
        sheets.load(sheetId, user);
        Person person = people.lockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        String trimmed = alias == null ? "" : alias.trim();
        if (trimmed.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "alias required");
        }
        if (people.nameInUse(sheetId, trimmed, null) || aliases.aliasInUse(sheetId, trimmed)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "name already in use");
        }
        aliases.saveAndFlush(new PersonAlias(sheetId, person.getId(), trimmed));
        events.publishEvent(PersonChanged.aliasAdded(user, person, trimmed));
        return person;
    }

    /** Every patron named on the sheet, in the order they were named. */
    @Transactional(readOnly = true)
    public List<PersonPatron> patrons(String sheetId) {
        return patrons.findBySheetIdOrderByIdAsc(sheetId);
    }

    /** The ids of the people on the sheet the user watches. */
    @Transactional(readOnly = true)
    public java.util.Set<Long> watchedIds(String sheetId, String user) {
        return watches.findBySheetIdAndUserName(sheetId, user).stream().map(PersonWatch::getPersonId)
                .collect(java.util.stream.Collectors.toSet());
    }

    /** Start ({@code on}) or stop the user watching the person; a watch already as asked writes nothing. A user who
     *  starts watching again is a watcher from then. */
    @Transactional
    public Person watch(String sheetId, String user, long id, boolean on) {
        sheets.load(sheetId, user);
        Person person = people.lockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        var existing = watches.findByPersonIdAndUserName(person.getId(), user);
        if (on && existing.isEmpty()) {
            watches.saveAndFlush(new PersonWatch(sheetId, person.getId(), user));
            events.publishEvent(PersonChanged.watched(user, person));
        } else if (!on && existing.isPresent()) {
            watches.delete(existing.get());
            watches.flush();
            events.publishEvent(PersonChanged.unwatched(user, person));
        }
        return person;
    }

    /** Name another person on the sheet as the person's patron; refused for the person themselves and for a
     *  patron they have already named. */
    @Transactional
    public Person addPatron(String sheetId, String user, long id, long patronId) {
        sheets.load(sheetId, user);
        Person person = people.lockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        Person patron = people.findByIdAndSheetId(patronId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "no such patron"));
        if (patron.getId().equals(person.getId())) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "a person cannot be their own patron");
        }
        if (patrons.existsByPersonIdAndPatronId(person.getId(), patron.getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "already a patron");
        }
        patrons.saveAndFlush(new PersonPatron(sheetId, person.getId(), patron.getId()));
        events.publishEvent(PersonChanged.patronAdded(user, person, patron));
        return person;
    }

    /** Add a person to the sheet. */
    @Transactional
    public Person add(String sheetId, String user, String name, Grade grade, String terms, String contact) {
        Integer days = termsOf(terms);
        sheets.load(sheetId, user);
        Rollup.Snapshot before = rollup.snapshot(sheetId);
        String trimmed = uniqueName(sheetId, name, null);
        String contactKey = uniqueContact(sheetId, contact, null);
        Person person = new Person(sheetId, trimmed, grade);
        person.setTerms(days);
        person.setContact(contactKey);
        Person saved = people.saveAndFlush(person);
        events.publishEvent(PersonChanged.added(user, saved, grade));
        rollup.audit(sheetId, user, before);
        return saved;
    }

    /** Change a person's name and record their grade from {@code from} (blank: the sheet's today), keeping the grades
     *  already recorded; a grade left as the row showed it (the one in force on the sheet's today) with a blank
     *  from-date records nothing. Refused when the person has been saved since the editor loaded {@code version}. */
    @Transactional
    public Person update(String sheetId, String user, long id, long version, String name, Grade grade, String from,
                         String terms, String contact) {
        Integer days = termsOf(terms);
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        Rollup.Snapshot before = rollup.snapshot(sheetId);
        if (person.getVersion() != version) {
            throw new ResponseStatusException(HttpStatus.PRECONDITION_FAILED, "edited by someone else");
        }
        LocalDate today = sheets.today(sheetId);
        boolean fromBlank = from == null || from.isBlank();
        LocalDate on = fromBlank ? today : parseDate(from);
        person.setName(uniqueName(sheetId, name, id));
        boolean termsChanged = !java.util.Objects.equals(person.getTerms(), days);
        person.setTerms(days);
        String contactKey = uniqueContact(sheetId, contact, id);
        boolean contactChanged = !java.util.Objects.equals(person.getContact(), contactKey);
        person.setContact(contactKey);
        if (!(fromBlank && person.gradeOn(today) == grade)) {
            person.gradeFrom(on, grade);
        }
        Person saved = people.saveAndFlush(person);
        events.publishEvent(PersonChanged.edited(user, saved, saved.gradeOn(today), termsChanged,
                contactChanged));
        rollup.audit(sheetId, user, before);
        return saved;
    }

    /** Give the selected people {@code grade} from {@code from} (blank: the sheet's today), each in list order exactly
     *  as saving them through the person form would (their name and terms kept), in one transaction: a refusal for any
     *  one writes nothing. How many were changed. */
    @Transactional
    public int bulkGrade(String sheetId, String user, java.util.Collection<Long> ids, Grade grade, String from) {
        if (from != null && !from.isBlank()) parseDate(from);
        java.util.Set<Long> selected = java.util.Set.copyOf(ids);
        List<Person> chosen = list(sheetId).stream().filter(p -> selected.contains(p.getId())).toList();
        if (chosen.size() != selected.size()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person");
        }
        for (Person p : chosen) {
            update(sheetId, user, p.getId(), p.getVersion(), p.getName(), grade, from,
                    p.getTerms() == null ? null : String.valueOf(p.getTerms()), p.getContact());
        }
        return chosen.size();
    }

    /** Retire a person from a date (blank: the sheet's today). They count as retired at once, whatever the date;
     *  from the day the date is reached their OPEN and PENDING claims count in no live total. */
    @Transactional
    public Person retire(String sheetId, String user, long id, String from) {
        sheets.load(sheetId, user);
        Person person = people.lockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        LocalDate on = from == null || from.isBlank() ? sheets.today(sheetId) : parseDate(from);
        Rollup.Snapshot before = rollup.snapshot(sheetId);
        person.setRetiredFrom(on);
        Person saved = people.saveAndFlush(person);
        events.publishEvent(PersonChanged.retired(user, saved));
        // a retirement date already reached takes their OPEN and PENDING claims out of the live totals
        rollup.audit(sheetId, user, before);
        return saved;
    }

    /** Add a hold on a person from {@code from} (blank: the sheet's today) to {@code to} (blank: open-ended): their
     *  OPEN claims dated within it count in no live total. Refused when the to-date is before the from-date. */
    @Transactional
    public Person hold(String sheetId, String user, long id, String from, String to) {
        sheets.load(sheetId, user);
        Person person = people.lockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        LocalDate start = from == null || from.isBlank() ? sheets.today(sheetId) : parseDate(from);
        LocalDate end = to == null || to.isBlank() ? null : parseDate(to);
        if (end != null && end.isBefore(start)) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "to-date before from-date");
        }
        Rollup.Snapshot before = rollup.snapshot(sheetId);
        person.hold(start, end);
        Person saved = people.saveAndFlush(person);
        events.publishEvent(PersonChanged.held(user, saved, start));
        rollup.audit(sheetId, user, before);
        return saved;
    }

    /** A person's own terms: a whole number of days, or blank for none. */
    private static Integer termsOf(String text) {
        if (text == null || text.isBlank()) return null;
        if (!text.trim().matches("\\d{1,4}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "the terms are a number of days");
        }
        return Integer.valueOf(text.trim());
    }

    private static LocalDate parseDate(String text) {
        try {
            return LocalDate.parse(text.trim());
        } catch (DateTimeParseException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "not a date");
        }
    }

    /** The contact without surrounding spaces and lower-cased (blank: none); refused when another person on the
     *  sheet has it. */
    private String uniqueContact(String sheetId, String contact, Long exceptId) {
        if (contact == null || contact.isBlank()) return null;
        String key = contact.trim().toLowerCase(java.util.Locale.ROOT);
        if (people.contactInUse(sheetId, key, exceptId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "contact already in use");
        }
        return key;
    }

    /** The name without surrounding spaces; refused when another person on the sheet has it, or anyone on the sheet
     *  has it as an alias, ignoring case. */
    private String uniqueName(String sheetId, String name, Long exceptId) {
        String trimmed = name.trim();
        if (people.nameInUse(sheetId, trimmed, exceptId) || aliases.aliasInUse(sheetId, trimmed)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "name already in use");
        }
        return trimmed;
    }
}
