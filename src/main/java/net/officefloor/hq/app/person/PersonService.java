package net.officefloor.hq.app.person;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.AuditEvent;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import net.officefloor.hq.app.rollup.RollupService;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class PersonService {

    private final PersonRepository people;
    private final SheetService sheets;
    private final ApplicationEventPublisher events;
    private final RollupService rollup;
    private final PersonPatronRepository patrons;
    private final PersonWatchRepository watches;

    public PersonService(PersonRepository people, SheetService sheets, ApplicationEventPublisher events,
            RollupService rollup, PersonPatronRepository patrons, PersonWatchRepository watches) {
        this.watches = watches;
        this.patrons = patrons;
        this.rollup = rollup;
        this.people = people;
        this.sheets = sheets;
        this.events = events;
    }

    @Transactional(readOnly = true)
    public List<Person> list(String sheetId) {
        sheets.get(sheetId);
        return people.findBySheetIdOrderByIdAsc(sheetId);
    }

    @Transactional
    public Person add(String sheetId, String name, String grade, String user) {
        return add(sheetId, name, grade, null, user);
    }

    /** Add a person with their own terms in days (null: none). */
    @Transactional
    public Person add(String sheetId, String name, String grade, Integer terms, String user) {
        return rollup.tracking(sheetId, user, () -> {
            sheets.get(sheetId);
            String trimmed = name.strip();
            requireUnique(sheetId, trimmed, null);
            Person person = new Person(sheetId, trimmed, grade);
            person.setTerms(terms);
            Person saved = people.save(person);
            audit("PERSON_ADDED", sheetId, user, saved, terms != null ? "terms=" + terms : null);
            return saved;
        });
    }

    @Transactional
    public Person update(String sheetId, Long id, String name, String grade, LocalDate gradeFrom, Integer terms,
            String user, Long version) {
        return rollup.tracking(sheetId, user, () -> {
            Person person = people.findByIdAndSheetId(id, sheetId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
            if (version != null && version != person.getVersion()) {
                throw new ObjectOptimisticLockingFailureException(Person.class, id);
            }
            String trimmed = name.strip();
            requireUnique(sheetId, trimmed, person.getId());
            person.setName(trimmed);
            // Terms changed from what the person had are recorded on the audit line (blank when cleared).
            String termsChange = java.util.Objects.equals(terms, person.getTerms()) ? null
                    : "terms=" + (terms != null ? terms : "");
            person.setTerms(terms);
            // A blank from-date takes the sheet's today, but then a grade left as the row shows it is not recorded.
            LocalDate today = sheets.today(sheetId);
            if (gradeFrom != null || !grade.equals(person.gradeOn(today))) {
                person.setGradeFrom(gradeFrom != null ? gradeFrom : today, grade);
            }
            // Flushed here so a save that raced another one is refused before it is audited.
            Person saved = people.saveAndFlush(person);
            audit("PERSON_EDITED", sheetId, user, saved, termsChange);
            return saved;
        });
    }

    /**
     * Retire the person from a date (a missing one takes the sheet's today); they count as retired at once,
     * and from the day the date is reached their open claims leave the live totals. Followed by the rollup
     * lines for the figures it moved.
     */
    @Transactional
    public Person retire(String sheetId, Long id, LocalDate date, String user) {
        return rollup.tracking(sheetId, user, () -> {
            LocalDate from = date != null ? date : sheets.today(sheetId);
            Person person = people.findByIdAndSheetId(id, sheetId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
            person.setRetiredFrom(from);
            Person saved = people.saveAndFlush(person);
            events.publishEvent(new AuditEvent("PERSON_RETIRED", sheetId, user.strip(),
                    "name=" + saved.getName(), "from=" + from));
            return saved;
        });
    }

    /**
     * Put the person on hold from a date (a missing one takes the sheet's today) to an optional to-date;
     * a to-date before the from-date is refused. Followed by the rollup lines for the figures it moved.
     */
    @Transactional
    public Person hold(String sheetId, Long id, LocalDate from, LocalDate to, String user) {
        return rollup.tracking(sheetId, user, () -> {
            Person person = people.findByIdAndSheetId(id, sheetId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
            LocalDate start = from != null ? from : sheets.today(sheetId);
            if (to != null && to.isBefore(start)) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "The hold ends before it starts");
            }
            person.addHold(new Hold(start, to));
            Person saved = people.saveAndFlush(person);
            events.publishEvent(new AuditEvent("PERSON_HELD", sheetId, user.strip(),
                    "name=" + saved.getName(), "from=" + start));
            return saved;
        });
    }

    /** Each person's patrons (by id), keyed by the person's id, in the order they were named. */
    @Transactional(readOnly = true)
    public Map<Long, List<Long>> patrons(String sheetId) {
        Map<Long, List<Long>> byPerson = new HashMap<>();
        for (PersonPatron link : patrons.findBySheetIdOrderByIdAsc(sheetId)) {
            byPerson.computeIfAbsent(link.getPersonId(), k -> new ArrayList<>()).add(link.getPatronId());
        }
        return byPerson;
    }

    /**
     * Name another person on the sheet as the person's patron. Naming themselves, someone not on the
     * sheet, or a patron they already have is refused.
     */
    @Transactional
    public Person addPatron(String sheetId, Long id, Long patronId, String user) {
        Person person = people.lockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        Person patron = people.findByIdAndSheetId(patronId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "No such patron"));
        if (person.getId().equals(patron.getId())) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "A person cannot be their own patron");
        }
        if (patrons.existsByPersonIdAndPatronId(person.getId(), patron.getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Already a patron");
        }
        patrons.saveAndFlush(new PersonPatron(sheetId, person.getId(), patron.getId()));
        events.publishEvent(new AuditEvent("PATRON_ADDED", sheetId, user.strip(),
                "name=" + person.getName(), "patron=" + patron.getName()));
        return person;
    }

    /** The ids of the people the user watches on the sheet. */
    @Transactional(readOnly = true)
    public List<Long> watched(String sheetId, String user) {
        sheets.get(sheetId);
        return watches.findBySheetIdAndUserName(sheetId, user.strip()).stream().map(PersonWatch::getPersonId).toList();
    }

    /**
     * Start ({@code on}) or stop watching the person as the user. Asking for the state already held
     * changes nothing and records nothing.
     */
    @Transactional
    public Person watch(String sheetId, Long id, boolean on, String user) {
        Person person = people.lockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        String who = user.strip();
        var existing = watches.findByPersonIdAndUserName(person.getId(), who);
        if (on && existing.isEmpty()) {
            watches.saveAndFlush(new PersonWatch(sheetId, person.getId(), who));
            events.publishEvent(new AuditEvent("PERSON_WATCHED", sheetId, who, "name=" + person.getName()));
        } else if (!on && existing.isPresent()) {
            watches.delete(existing.get());
            watches.flush();
            events.publishEvent(new AuditEvent("PERSON_UNWATCHED", sheetId, who, "name=" + person.getName()));
        }
        return person;
    }

    /** One NOTIFY line per user watching the person, in the order they started watching. */
    public void notifyWatchers(String sheetId, String user, Person person, String number) {
        for (PersonWatch w : watches.findByPersonIdOrderByIdAsc(person.getId())) {
            events.publishEvent(new AuditEvent("NOTIFY", sheetId, user.strip(), "user=" + w.getUserName(),
                    "person=" + person.getName(), "number=" + number));
        }
    }

    /** The sheet's today, which decides the grade the list shows. */
    @Transactional(readOnly = true)
    public LocalDate today(String sheetId) {
        return sheets.today(sheetId);
    }

    /** The person's grade in force on the sheet's today, as the list shows it. */
    @Transactional(readOnly = true)
    public String gradeToday(String sheetId, Person p) {
        return p.gradeOn(sheets.today(sheetId));
    }

    /** Records the change; it is written to the audit file only if the transaction commits. */
    private void audit(String event, String sheetId, String user, Person p, String extra) {
        List<String> fields = new ArrayList<>(List.of("name=" + p.getName(), "grade=" + gradeToday(sheetId, p)));
        if (extra != null) {
            fields.add(extra);
        }
        events.publishEvent(new AuditEvent(event, sheetId, user.strip(), fields.toArray(String[]::new)));
    }

    /** Refuses a name already used by another person on the sheet (ignoring case). */
    private void requireUnique(String sheetId, String name, Long self) {
        boolean taken = people.findBySheetIdAndNameIgnoreCase(sheetId, name).stream()
                .anyMatch(p -> !p.getId().equals(self));
        if (taken) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Name already in use");
        }
    }
}
