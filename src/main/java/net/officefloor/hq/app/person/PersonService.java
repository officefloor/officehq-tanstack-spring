package net.officefloor.hq.app.person;

import net.officefloor.hq.app.claim.SheetTag;
import net.officefloor.hq.app.claim.SheetTagRepository;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.Map;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.grade.GradeService;
import net.officefloor.hq.app.sheet.SheetService;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.role.Role;
import net.officefloor.hq.app.role.RoleService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class PersonService {

    private final PersonRepository people;
    private final SheetService sheets;
    private final Audit audit;
    private final RollupService rollup;
    private final PersonPatronRepository patrons;
    private final SheetTagRepository sheetTags;
    private final PersonSnapshotRepository snapshots;
    private final RoleService roles;
    private final GradeService grades;

    public PersonService(PersonRepository people, SheetService sheets, Audit audit, RollupService rollup,
            PersonPatronRepository patrons, SheetTagRepository sheetTags, PersonSnapshotRepository snapshots,
            RoleService roles, GradeService grades) {
        this.grades = grades;
        this.roles = roles;
        this.snapshots = snapshots;
        this.patrons = patrons;
        this.sheetTags = sheetTags;
        this.rollup = rollup;
        this.people = people;
        this.sheets = sheets;
        this.audit = audit;
    }

    /** The sheet's today: the grade a person shows is the one in force on it. */
    public LocalDate today(String sheetId) {
        return sheets.today(sheetId);
    }

    /** The people on a sheet, in list order (by position; new people go to the end). */
    @Transactional(readOnly = true)
    public List<Person> list(String sheetId) {
        return people.findBySheetIdOrderByPositionAscIdAsc(sheetId);
    }

    /** The snapshot lines of each of these people, by person id, oldest first: "<the day left> <due-total>". */
    @Transactional(readOnly = true)
    public Map<Long, List<String>> snapshotLines(List<Person> of) {
        Map<Long, List<String>> byPerson = new HashMap<>();
        if (of.isEmpty()) {
            return byPerson;
        }
        for (PersonSnapshot s : snapshots.findByPersonIdInOrderByIdAsc(of.stream().map(Person::getId).toList())) {
            byPerson.computeIfAbsent(s.getPersonId(), k -> new ArrayList<>()).add(s.getDay() + " " + s.getDueTotal());
        }
        return byPerson;
    }

    /**
     * Compare two snapshot dates: one line per person in list order, "<name> <then> <now>", where
     * {@code then} is the due-total of the SNAPSHOT written when the sheet's today was changed away
     * from {@code from} (empty when there is none), and {@code now} likewise for {@code to}, or the
     * person's due-total now when {@code to} is null. A line is trimmed: an empty figure leaves no
     * trailing space. A blank from-date is the sheet's today. When the day was left more than once, the latest snapshot of it counts.
     */
    @Transactional(readOnly = true)
    public List<String> compareSnapshots(String sheetId, LocalDate from, LocalDate to) {
        List<Person> all = list(sheetId);
        if (all.isEmpty()) {
            return List.of();
        }
        LocalDate fromDay = from != null ? from : today(sheetId);
        Map<Long, String> thenBy = new HashMap<>();
        Map<Long, String> nowBy = new HashMap<>();
        for (PersonSnapshot s : snapshots.findByPersonIdInOrderByIdAsc(all.stream().map(Person::getId).toList())) {
            if (s.getDay().equals(fromDay)) {
                thenBy.put(s.getPersonId(), s.getDueTotal());
            }
            if (to != null && s.getDay().equals(to)) {
                nowBy.put(s.getPersonId(), s.getDueTotal());
            }
        }
        if (to == null) {
            rollup.snapshot(sheetId).people().forEach((id, f) -> nowBy.put(id, f.dueTotal()));
        }
        return all.stream().map(p -> (p.getName() + " " + thenBy.getOrDefault(p.getId(), "") + " "
                + nowBy.getOrDefault(p.getId(), "")).stripTrailing()).toList();
    }

    /** The ids of the patrons each of these people has named, by person id, in the order named. */
    @Transactional(readOnly = true)
    public Map<Long, List<Long>> patronIds(List<Person> of) {
        Map<Long, List<Long>> byPerson = new HashMap<>();
        if (of.isEmpty()) {
            return byPerson;
        }
        for (PersonPatron pp : patrons.findByPersonIdInOrderByIdAsc(of.stream().map(Person::getId).toList())) {
            byPerson.computeIfAbsent(pp.getPersonId(), k -> new ArrayList<>()).add(pp.getPatronId());
        }
        return byPerson;
    }

    /**
     * Name another person on the sheet as a patron of this person. Refused (409) for the person
     * themselves or a patron already named; 404 when either is not on the sheet.
     */
    @Transactional
    public Person addPatron(String sheetId, Long id, Long patronId, String by) {
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        Person patron = people.findByIdAndSheetId(patronId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such patron"));
        if (person.getId().equals(patron.getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a person cannot be their own patron");
        }
        if (patrons.existsByPersonIdAndPatronId(person.getId(), patron.getId())) {
            throw patronTaken();
        }
        try {
            patrons.saveAndFlush(new PersonPatron(person.getId(), patron.getId()));
        } catch (DataIntegrityViolationException e) {
            throw patronTaken();
        }
        audit.change("PATRON_ADDED", sheetId, by, "name", person.getName(), "patron", patron.getName());
        return person;
    }

    private static ResponseStatusException patronTaken() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "already a patron of this person");
    }

    /** Add a person to the sheet. */
    @Transactional
    public Person add(String sheetId, String name, String grade, Integer terms, String contact, String by) {
        return add(sheetId, name, grade, terms, contact, null, by);
    }

    /**
     * Add a person to the sheet, with tags (lower-case, sorted, comma separated; none: no tags); each
     * tag is kept as used on the sheet.
     */
    @Transactional
    public Person add(String sheetId, String name, String grade, Integer terms, String contact, String personTags,
            String by) {
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        sheets.load(sheetId);
        grades.requireChoosable(sheetId, grade);
        if (people.existsBySheetIdAndNameIgnoreCase(sheetId, name) || people.aliasInUse(sheetId, name, null)
                || treeNames(sheetId).contains(key(name))) {
            throw nameInUse();
        }
        if (contact != null && people.existsBySheetIdAndContact(sheetId, contact)) {
            throw contactInUse();
        }
        Person person = new Person(sheetId, name, grade);
        person.setTerms(terms);
        person.setContact(contact);
        person.setTags(personTags);
        person.setPosition(people.nextPosition(sheetId));
        Person saved = save(person);
        useTags(sheetId, personTags);
        List<Object> fields = new ArrayList<>(List.of("name", name, "grade", grade));
        if (terms != null) {
            fields.addAll(List.of("terms", terms));
        }
        if (contact != null) {
            fields.addAll(List.of("contact", contact));
        }
        audit.change("PERSON_ADDED", sheetId, by, fields.toArray());
        rollup.report(sheetId, by, before);
        return saved;
    }

    /**
     * Change a person's name and record their grade from a from-date (a missing date takes the sheet's
     * today), as edited from the given version of the person; the grades already recorded are kept.
     * A save leaving the grade as the row showed it (the grade in force on the sheet's today), with no
     * from-date, records no grade. Refused (412) when someone else has saved the person since that
     * version was loaded. The person's own terms are set to those given (none: cleared).
     */
    @Transactional
    public Person edit(String sheetId, Long id, long version, String name, String grade, LocalDate gradeFrom,
            Integer terms, String contact, String by) {
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        return edit(sheetId, id, version, name, grade, gradeFrom, terms, contact, person.getTags(), by);
    }

    /** Edit a person, as above, setting their tags (lower-case, sorted, comma separated; none: cleared). */
    @Transactional
    public Person edit(String sheetId, Long id, long version, String name, String grade, LocalDate gradeFrom,
            Integer terms, String contact, String personTags, String by) {
        return edit(sheetId, id, version, name, grade, gradeFrom, terms, null, contact, personTags, by);
    }

    /**
     * Edit a person, as above, recording their terms from a from-date: with one, the terms (none:
     * cleared) are recorded from that date, keeping those already recorded (replacing any from that
     * very date); without one, they are their terms from the beginning of time, as before.
     */
    @Transactional
    public Person edit(String sheetId, Long id, long version, String name, String grade, LocalDate gradeFrom,
            Integer terms, LocalDate termsFrom, String contact, String personTags, String by) {
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        if (person.getVersion() != version) {
            throw staleVersion();
        }
        if (people.existsBySheetIdAndNameIgnoreCaseAndIdNot(sheetId, name, id)
                || people.aliasInUse(sheetId, name, id)) {
            throw nameInUse();
        }
        // a person clashing with the sheet's tree is only saved once renamed to a name that does not
        // clash (and with no alias that does)
        if (clashing(name, person.getAliases(), treeNames(sheetId))) {
            throw nameInUse();
        }
        if (contact != null && people.existsBySheetIdAndContactAndIdNot(sheetId, contact, id)) {
            throw contactInUse();
        }
        LocalDate today = sheets.today(sheetId);
        person.setName(name);
        if (gradeFrom != null || !grade.equals(person.gradeOn(today))) {
            // a grade left as it was, with no from-date, is not a choice of it: a retired one is kept
            grades.requireChoosable(sheetId, grade);
            person.setGradeFrom(grade, gradeFrom != null ? gradeFrom : today);
        }
        boolean termsChanged;
        if (termsFrom != null) {
            termsChanged = person.setTermsFrom(terms, termsFrom);
        } else {
            // a change of the terms from the beginning of time, or terms other than those the row
            // showed (in force on the sheet's today), is a change of the person's terms
            termsChanged = !java.util.Objects.equals(terms, person.getTerms())
                    || !java.util.Objects.equals(terms, person.termsOn(today));
            person.setTerms(terms);
        }
        boolean contactChanged = !java.util.Objects.equals(contact, person.getContact());
        person.setContact(contact);
        person.setTags(personTags);
        Person saved = save(person);
        useTags(sheetId, personTags);
        List<Object> fields = new ArrayList<>(List.of("name", name, "grade", saved.gradeOn(today)));
        if (termsChanged) {
            Integer inForce = saved.termsOn(today);
            fields.addAll(List.of("terms", inForce == null ? "" : inForce));
        }
        if (contactChanged) {
            fields.addAll(List.of("contact", contact == null ? "" : contact));
        }
        audit.change("PERSON_EDITED", sheetId, by, fields.toArray());
        rollup.report(sheetId, by, before);
        return saved;
    }

    /**
     * Give a person a grade from the sheet's today, exactly as saving the person form with that grade
     * and a blank from-date would (the version is that its editor loaded): the name, terms, contact and
     * tags are kept.
     */
    @Transactional
    public Person grade(String sheetId, Long id, long version, String grade, String by) {
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        return edit(sheetId, id, version, person.getName(), grade, null, person.getTerms(), person.getContact(),
                person.getTags(), by);
    }

    /**
     * Retroactively give a person {@code into} in place of every grade record of {@code from} they
     * have (a grade merge); writes no audit of its own.
     */
    @Transactional
    public void regrade(String sheetId, Long id, String from, String into) {
        people.findByIdAndSheetId(id, sheetId).ifPresent(person -> {
            if (person.regrade(from, into)) {
                save(person);
            }
        });
    }

    /**
     * Give a person an alias (already trimmed). Refused (400) when blank; refused (409) when it equals,
     * without regard to case, any name or alias on the sheet (the person's own included) or on any other
     * sheet of its tree (its ancestors and descendants).
     */
    @Transactional
    public Person addAlias(String sheetId, Long id, String alias, String by) {
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        if (alias == null || alias.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "an alias is required");
        }
        if (people.existsBySheetIdAndNameIgnoreCase(sheetId, alias) || people.aliasInUse(sheetId, alias, null)
                || treeNames(sheetId).contains(key(alias))) {
            throw nameInUse();
        }
        person.addAlias(alias);
        Person saved = save(person);
        audit.change("PERSON_ALIAS_ADDED", sheetId, by, "name", person.getName(), "alias", alias);
        return saved;
    }

    /**
     * Swap a person with the one above ({@code up}) or below them in the list. Refused (409) for the
     * top row moving up or the bottom row moving down. The person's version is left as it is: their
     * place in the list is not part of what their editor saves.
     */
    @Transactional
    public Person move(String sheetId, Long id, boolean up, String by) {
        List<Person> all = people.findBySheetIdOrderByPositionAscIdAsc(sheetId);
        int at = -1;
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).getId().equals(id)) {
                at = i;
            }
        }
        if (at < 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person");
        }
        int to = up ? at - 1 : at + 1;
        if (to < 0 || to >= all.size()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    up ? "the top person cannot move up" : "the bottom person cannot move down");
        }
        Person person = all.get(at);
        Person other = all.get(to);
        // renumber the whole list in its new order, so equal or missing positions cannot tie
        all.set(at, other);
        all.set(to, person);
        for (int i = 0; i < all.size(); i++) {
            Person p = all.get(i);
            if (p.getPosition() != i + 1) {
                people.setPosition(p.getId(), i + 1);
            }
        }
        audit.change("PERSON_MOVED", sheetId, by, "name", person.getName(), "position", to + 1);
        return people.findByIdAndSheetId(id, sheetId).orElseThrow();
    }

    /** Retire a person from a date (a missing date takes the sheet's today). */
    @Transactional
    public Person retire(String sheetId, Long id, LocalDate from, String by) {
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        LocalDate on = from != null ? from : sheets.today(sheetId);
        person.setRetiredFrom(on);
        Person saved = save(person);
        audit.change("PERSON_RETIRED", sheetId, by, "name", person.getName(), "from", on);
        rollup.report(sheetId, by, before);
        return saved;
    }

    /**
     * Unretire a retired person on the sheet's today: their retirement is kept as a past one, from its
     * from-date to today. Refused (409) for anyone not retired.
     */
    @Transactional
    public Person unretire(String sheetId, Long id, String by) {
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        if (!person.isRetired()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, person.getName() + " is not retired");
        }
        LocalDate on = sheets.today(sheetId);
        person.unretire(on);
        Person saved = save(person);
        audit.change("PERSON_UNRETIRED", sheetId, by, "name", person.getName(), "on", on);
        rollup.report(sheetId, by, before);
        return saved;
    }

    /**
     * Flag a person with a reason until a date (a missing date takes the sheet's today), replacing any
     * flag they had. Refused (409) for a user who is not a steward, and (400) for a blank reason.
     */
    @Transactional
    public Person flag(String sheetId, Long id, String reason, LocalDate until, String by) {
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        if (roles.roleOf(sheetId, by) != Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "only a steward may flag a person");
        }
        String why = reason == null ? "" : reason.trim();
        if (why.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a flag needs a reason");
        }
        LocalDate on = until != null ? until : sheets.today(sheetId);
        person.flag(why, on);
        Person saved = save(person);
        audit.change("PERSON_FLAGGED", sheetId, by, "name", person.getName(), "reason", why, "until", on);
        return saved;
    }

    /**
     * Name a person's approver: the user who may approve or reject their PENDING claims as a steward
     * may. Refused (400) for a blank name.
     */
    @Transactional
    public Person setApprover(String sheetId, Long id, String user, String by) {
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        String who = user == null ? "" : user.trim();
        if (who.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "an approver needs a user name");
        }
        person.setApprover(who);
        Person saved = save(person);
        audit.change("APPROVER_SET", sheetId, by, "name", person.getName(), "user", who);
        return saved;
    }

    /**
     * Put a person on hold from a date (a missing date takes the sheet's today) to an optional to-date.
     * Refused (400) when the to-date is before the from-date.
     */
    @Transactional
    public Person hold(String sheetId, Long id, LocalDate from, LocalDate to, String by) {
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        LocalDate on = from != null ? from : sheets.today(sheetId);
        if (to != null && to.isBefore(on)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "the to-date is before the from-date");
        }
        person.addHold(on, to);
        Person saved = save(person);
        audit.change("PERSON_HELD", sheetId, by, "name", person.getName(), "from", on);
        rollup.report(sheetId, by, before);
        return saved;
    }

    /**
     * Every name and alias (lower-cased) in use on the other sheets of the sheet's tree: its ancestors
     * and descendants among the sheets that exist.
     */
    @Transactional(readOnly = true)
    public Set<String> treeNames(String sheetId) {
        return people.namesAndAliasesOn(sheets.tree(sheetId), null);
    }

    /** Whether the person's name or any alias is used on another sheet of their sheet's tree. */
    @Transactional(readOnly = true)
    public boolean clashing(Person person) {
        return clashing(person, treeNames(person.getSheetId()));
    }

    /** Whether the person's name or any alias is among the tree's names (see {@link #treeNames}). */
    public static boolean clashing(Person person, Set<String> treeNames) {
        return clashing(person.getName(), person.getAliases(), treeNames);
    }

    private static boolean clashing(String name, List<String> aliases, Set<String> treeNames) {
        if (treeNames.isEmpty()) {
            return false;
        }
        return treeNames.contains(key(name)) || aliases.stream().anyMatch(a -> treeNames.contains(key(a)));
    }

    /** A name or alias as names are compared: without regard to case. */
    public static String key(String name) {
        return name.toLowerCase(Locale.ROOT);
    }

    /** Save, refusing a name another person took meanwhile (the store keeps names unique). */
    private Person save(Person person) {
        try {
            return people.saveAndFlush(person);
        } catch (DataIntegrityViolationException e) {
            throw nameInUse();
        } catch (OptimisticLockingFailureException e) {
            throw staleVersion();
        }
    }

    private static ResponseStatusException staleVersion() {
        return new ResponseStatusException(HttpStatus.PRECONDITION_FAILED,
                "someone else saved this person since it was loaded");
    }

    /** Keep each of a person's tags (comma separated; none: no tags) as used on the sheet. */
    public void useTags(String sheetId, String personTags) {
        if (personTags == null) {
            return;
        }
        for (String tag : personTags.split(",")) {
            if (!sheetTags.existsBySheetIdAndTag(sheetId, tag)) {
                sheetTags.saveAndFlush(new SheetTag(sheetId, tag));
            }
        }
    }

    private static ResponseStatusException contactInUse() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "contact already in use on this sheet");
    }

    private static ResponseStatusException nameInUse() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "name already in use on this sheet");
    }
}
