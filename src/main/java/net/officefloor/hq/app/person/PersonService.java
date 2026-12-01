package net.officefloor.hq.app.person;

import net.officefloor.hq.app.access.ViewerGuard;
import net.officefloor.hq.app.access.AccessService;
import net.officefloor.hq.app.access.ActionRefusedException;
import net.officefloor.hq.app.access.Role;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.claim.SheetTag;
import net.officefloor.hq.app.grade.GradeService;
import net.officefloor.hq.app.claim.SheetTagRepository;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.SheetNotFoundException;
import net.officefloor.hq.app.sheet.SheetRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PersonService {

    private final PersonRepository people;
    private final PersonPatronRepository patrons;
    private final PersonWatchRepository watches;
    private final PersonSnapshotRepository snapshots;
    private final SheetRepository sheets;
    private final Audit audit;
    private final RollupService rollup;
    private final SheetService sheetService;

    private final ViewerGuard viewers;
    private final AccessService access;
    private final SheetTagRepository sheetTags;
    private final GradeService grades;

    public PersonService(PersonRepository people, PersonPatronRepository patrons, PersonWatchRepository watches, PersonSnapshotRepository snapshots, SheetRepository sheets, Audit audit, RollupService rollup,
            SheetService sheetService, ViewerGuard viewers, SheetTagRepository sheetTags, AccessService access, GradeService grades) {
        this.grades = grades;
        this.access = access;
        this.sheetTags = sheetTags;
        this.viewers = viewers;
        this.people = people;
        this.patrons = patrons;
        this.watches = watches;
        this.snapshots = snapshots;
        this.sheetService = sheetService;
        this.rollup = rollup;
        this.sheets = sheets;
        this.audit = audit;
    }

    /** The sheet's people, in list order. */
    @Transactional(readOnly = true)
    public List<Person> list(String sheetId) {
        requireSheet(sheetId);
        return people.findBySheetIdOrderByListPositionAscIdAsc(sheetId);
    }

    @Transactional
    public Person add(String sheetId, String user, String name, String grade, Integer terms) {
        return add(sheetId, user, name, grade, terms, null);
    }

    @Transactional
    public Person add(String sheetId, String user, String name, String grade, Integer terms, String contact) {
        return add(sheetId, user, name, grade, terms, contact, null);
    }

    /** Add a person carrying the tags given (comma separated; blank or null: none). */
    @Transactional
    public Person add(String sheetId, String user, String name, String grade, Integer terms, String contact,
            String tagText) {
        return add(sheetId, user, name, grade, terms, null, contact, tagText);
    }

    /** Add a person; their terms are recorded from `termsFrom` when given, else from the beginning of time. */
    @Transactional
    public Person add(String sheetId, String user, String name, String grade, Integer terms, LocalDate termsFrom,
            String contact, String tagText) {
        viewers.requireEditor(sheetId, user);
        requireSheet(sheetId);
        requireNameFree(sheetId, name, null);
        requireContactFree(sheetId, contact, null);
        grades.requireChoosable(sheetId, grade);
        RollupService.Snapshot before = rollup.capture(sheetId);
        Person fresh = new Person(sheetId, name, grade);
        if (termsFrom == null) {
            fresh.setTerms(terms);
        } else {
            fresh.setTermsFrom(termsFrom, terms);
        }
        fresh.setContact(contact);
        fresh.setTags(tagText);
        fresh.setListPosition(people.maxListPosition(sheetId) + 1);
        Person person = people.saveAndFlush(fresh);
        noteTags(sheetId, person);
        List<String> fields = new ArrayList<>(List.of("name=" + person.getName(), "grade=" + grade));
        Integer termsToday = person.termsOn(sheetService.today(sheetId));
        if (termsToday != null) {
            fields.add("terms=" + termsToday);
        }
        if (person.getContact() != null) {
            fields.add("contact=" + person.getContact());
        }
        audit.change("PERSON_ADDED", sheetId, user, fields.toArray(String[]::new));
        rollup.record(sheetId, user, before);
        return person;
    }

    /**
     * Saves a person's editor. `version` is the version of the person the editor loaded: when
     * someone else has saved the person since, the save is refused and nothing is stored. The grade
     * is recorded from `gradeFrom` (null: the sheet's today), keeping the grades already recorded —
     * except that a save leaving the grade in force today as it is, with no from-date, records none.
     */
    @Transactional
    public Person update(String sheetId, String user, Long id, long version, String name, String grade,
            LocalDate gradeFrom, Integer terms, String contact) {
        return update(sheetId, user, id, version, name, grade, gradeFrom, terms, contact, null);
    }

    /** Saves a person's editor (see above); a null `tagText` keeps the person's tags, a blank one removes them. */
    @Transactional
    public Person update(String sheetId, String user, Long id, long version, String name, String grade,
            LocalDate gradeFrom, Integer terms, String contact, String tagText) {
        return update(sheetId, user, id, version, name, grade, gradeFrom, true, terms, null, contact, tagText);
    }

    /**
     * Saves a person's editor (see above). When `termsGiven`, the terms are recorded from `termsFrom`,
     * keeping those already recorded (a from-date already recorded is replaced), or, with no from-date,
     * from the beginning of time; when not, the person's terms are kept as they are.
     */
    @Transactional
    public Person update(String sheetId, String user, Long id, long version, String name, String grade,
            LocalDate gradeFrom, boolean termsGiven, Integer terms, LocalDate termsFrom, String contact,
            String tagText) {
        viewers.requireEditor(sheetId, user);
        LocalDate today = sheetService.today(sheetId);
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, id));
        if (person.getVersion() != version) {
            throw new PersonChangedException(sheetId, id);
        }
        requireNameFree(sheetId, name, id);
        java.util.Set<String> elsewhere = keysElsewhereInTree(sheetId);
        if (person.getAliasesAsAdded().stream().map(Person::keyOf).anyMatch(elsewhere::contains)) {
            throw new DuplicatePersonNameException(sheetId, name.trim());
        }
        requireContactFree(sheetId, contact, id);
        boolean gradeChosen = gradeFrom != null || !grade.equals(person.gradeOn(today));
        if (gradeChosen) {
            // a grade recorded is a choice of it; leaving the grade in force as it is, undated, is not
            grades.requireChoosable(sheetId, grade);
        }
        RollupService.Snapshot before = rollup.capture(sheetId);
        person.setName(name);
        if (gradeChosen) {
            person.setGradeFrom(gradeFrom == null ? today : gradeFrom, grade);
        }
        boolean termsChanged = false;
        if (termsGiven && termsFrom != null) {
            termsChanged = person.setTermsFrom(termsFrom, terms);
        } else if (termsGiven) {
            // a change asked for: the terms given differ from those kept undated, or from those in force
            termsChanged = !java.util.Objects.equals(terms, person.getTerms())
                    || !java.util.Objects.equals(terms, person.termsOn(today));
            person.setTerms(terms);
        }
        boolean contactChanged = !java.util.Objects.equals(Person.contactOf(contact), person.getContact());
        person.setContact(contact);
        if (tagText != null) {
            person.setTags(tagText);
            noteTags(sheetId, person);
        }
        people.flush();
        List<String> fields = new ArrayList<>(List.of("name=" + person.getName(), "grade=" + person.gradeOn(today)));
        if (termsChanged) {
            Integer termsToday = person.termsOn(today);
            fields.add("terms=" + (termsToday == null ? "" : termsToday.toString()));
        }
        if (contactChanged) {
            fields.add("contact=" + (person.getContact() == null ? "" : person.getContact()));
        }
        audit.change("PERSON_EDITED", sheetId, user, fields.toArray(String[]::new));
        rollup.record(sheetId, user, before);
        return person;
    }

    /** Gives the person a grade from the sheet's today, exactly as saving their editor (opened now,
     *  with only the grade changed and a blank from-date) would. */
    @Transactional
    public Person regrade(String sheetId, String user, Long id, String grade) {
        Person current = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, id));
        return update(sheetId, user, id, current.getVersion(), current.getName(), grade, null,
                false, current.getTerms(), null, current.getContact(), null);
    }

    /** Retires the person from a date; a missing date takes the sheet's today. Once the sheet's today
     *  reaches it, their OPEN and PENDING claims not bound by a statement count in no live total. */
    @Transactional
    public Person retire(String sheetId, String user, Long id, LocalDate from) {
        viewers.requireEditor(sheetId, user);
        LocalDate today = sheetService.today(sheetId);
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, id));
        RollupService.Snapshot before = rollup.capture(sheetId);
        person.retire(from == null ? today : from);
        people.flush();
        audit.change("PERSON_RETIRED", sheetId, user, "name=" + person.getName(),
                "from=" + person.getRetiredFrom());
        // from the day their retirement date is reached, their OPEN and PENDING claims (unbound) leave the live totals
        rollup.record(sheetId, user, before);
        return person;
    }

    /** Unretires the person on the sheet's today: they are no longer retired, and the retirement is
     *  kept as a past one to today. Refused (writing nothing) when they are not retired. */
    @Transactional
    public Person unretire(String sheetId, String user, Long id) {
        viewers.requireEditor(sheetId, user);
        LocalDate today = sheetService.today(sheetId);
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, id));
        if (!person.isRetired()) {
            throw new PersonNotRetiredException(person.getName());
        }
        RollupService.Snapshot before = rollup.capture(sheetId);
        person.unretire(today);
        people.flush();
        audit.change("PERSON_UNRETIRED", sheetId, user, "name=" + person.getName(), "on=" + today);
        rollup.record(sheetId, user, before);
        return person;
    }

    /**
     * Puts the person on hold from a date (missing: the sheet's today) to an optional to-date. While it is
     * in force on the sheet's today they get no cut of a pool; their claims still count in every total.
     * Refused when the to-date is before the from-date.
     */
    @Transactional
    public Person hold(String sheetId, String user, Long id, LocalDate from, LocalDate to) {
        viewers.requireEditor(sheetId, user);
        LocalDate today = sheetService.today(sheetId);
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, id));
        LocalDate start = from == null ? today : from;
        if (to != null && to.isBefore(start)) {
            throw new InvalidHoldException("A hold's to-date may not be before its from-date.");
        }
        RollupService.Snapshot before = rollup.capture(sheetId);
        person.addHold(start, to);
        people.flush();
        audit.change("PERSON_HELD", sheetId, user, "name=" + person.getName(), "from=" + start);
        rollup.record(sheetId, user, before);
        return person;
    }

    /**
     * A steward flags the person with a reason until a date (inclusive): while the sheet's today is on or
     * before it, only a steward may open a claim of theirs. Refused for anyone but a steward and for a
     * blank reason.
     */
    @Transactional
    public Person flag(String sheetId, String user, Long id, String reason, LocalDate until) {
        viewers.requireEditor(sheetId, user);
        String by = user.trim();
        if (access.roleOf(sheetId, by) != Role.steward) {
            throw new ActionRefusedException("Only a steward may flag a person");
        }
        if (reason == null || reason.isBlank()) {
            throw new InvalidFlagException("A flag needs a reason.");
        }
        if (until == null) {
            throw new InvalidFlagException("A flag needs an until date.");
        }
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, id));
        String why = reason.trim();
        person.flag(why, until);
        people.flush();
        audit.change("PERSON_FLAGGED", sheetId, by, "name=" + person.getName(), "reason=" + why, "until=" + until);
        return person;
    }

    /**
     * Names the person's approver (blank names none): that user may approve or reject the person's
     * PENDING claims as a steward may.
     */
    @Transactional
    public Person setApprover(String sheetId, String user, Long id, String approver) {
        viewers.requireEditor(sheetId, user);
        String by = user.trim();
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, id));
        person.setApprover(approver);
        people.flush();
        String named = person.getApprover() == null ? "" : person.getApprover();
        audit.change("APPROVER_SET", sheetId, by, "name=" + person.getName(), "user=" + named);
        return person;
    }

    /**
     * Swaps the person with the one above them in the list (`up`) or below (`down`); refused for the
     * top person up and the bottom person down. Positions are renumbered from 1 in list order first.
     */
    @Transactional
    public Person move(String sheetId, String user, Long id, boolean up) {
        viewers.requireEditor(sheetId, user);
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, id));
        List<Person> listed = people.findBySheetIdOrderByListPositionAscIdAsc(sheetId);
        int at = listed.indexOf(person);
        int to = up ? at - 1 : at + 1;
        if (to < 0 || to >= listed.size()) {
            throw new PersonNotMovableException(person.getName() + (up ? " is already at the top." : " is already at the bottom."));
        }
        java.util.Collections.swap(listed, at, to);
        for (int i = 0; i < listed.size(); i++) {
            if (listed.get(i).getListPosition() != i + 1) {
                listed.get(i).setListPosition(i + 1);
            }
        }
        people.flush();
        audit.change("PERSON_MOVED", sheetId, user, "name=" + person.getName(), "position=" + (to + 1));
        return person;
    }

    /** Each person's patrons on the sheet (person id to patron ids, in the order they were named). */
    @Transactional(readOnly = true)
    public Map<Long, List<Long>> patrons(String sheetId) {
        Map<Long, List<Long>> byPerson = new HashMap<>();
        for (PersonPatron link : patrons.findBySheetIdOrderByIdAsc(sheetId)) {
            byPerson.computeIfAbsent(link.getPersonId(), k -> new ArrayList<>()).add(link.getPatronId());
        }
        return byPerson;
    }

    /** Names another person on the sheet as the person's patron; refused for themselves or a patron already named. */
    @Transactional
    public Person addPatron(String sheetId, String user, Long id, Long patronId) {
        viewers.requireEditor(sheetId, user);
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, id));
        Person patron = people.findByIdAndSheetId(patronId, sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, patronId));
        if (person.getId().equals(patron.getId())) {
            throw new InvalidPatronException(person.getName() + " cannot be their own patron");
        }
        if (patrons.existsByPersonIdAndPatronId(person.getId(), patron.getId())) {
            throw new InvalidPatronException(patron.getName() + " is already a patron of " + person.getName());
        }
        patrons.saveAndFlush(new PersonPatron(sheetId, person.getId(), patron.getId()));
        audit.change("PATRON_ADDED", sheetId, user, "name=" + person.getName(), "patron=" + patron.getName());
        return person;
    }

    /** Each person's watchers on the sheet (person id to user names, in the order they started watching). */
    @Transactional(readOnly = true)
    public Map<Long, List<String>> watchers(String sheetId) {
        Map<Long, List<String>> byPerson = new HashMap<>();
        for (PersonWatch w : watches.findBySheetIdOrderByIdAsc(sheetId)) {
            byPerson.computeIfAbsent(w.getPersonId(), k -> new ArrayList<>()).add(w.getUser());
        }
        return byPerson;
    }

    /** Each person's snapshot lines on the sheet (person id to "<day> <due-total>"), oldest first. */
    @Transactional(readOnly = true)
    public Map<Long, List<String>> snapshotLines(String sheetId) {
        Map<Long, List<String>> byPerson = new HashMap<>();
        for (PersonSnapshot s : snapshots.findBySheetIdOrderByIdAsc(sheetId)) {
            byPerson.computeIfAbsent(s.getPersonId(), k -> new ArrayList<>()).add(s.line());
        }
        return byPerson;
    }

    /** Two snapshot dates compared, one line per person in list order: "<name> <then> <now>". `then` is the
     *  due-total of the snapshot written when the sheet's today was changed away from `from` (empty when there
     *  is none); `now` likewise for `to`, or the person's due-total now when `to` is null. Lines are trimmed. */
    @Transactional(readOnly = true)
    public List<String> compareSnapshots(String sheetId, LocalDate from, LocalDate to) {
        List<Person> listed = list(sheetId);
        Map<Long, String> then = new HashMap<>();
        Map<Long, String> now = new HashMap<>();
        for (PersonSnapshot s : snapshots.findBySheetIdOrderByIdAsc(sheetId)) {
            // the latest snapshot of the day wins
            if (from != null && from.equals(s.getDay())) {
                then.put(s.getPersonId(), s.getDueTotal());
            }
            if (to != null && to.equals(s.getDay())) {
                now.put(s.getPersonId(), s.getDueTotal());
            }
        }
        if (to == null) {
            rollup.capture(sheetId).people().forEach((personId, f) -> now.put(personId,
                    f.dueTotal() == null ? "n/a" : f.dueTotal().setScale(2).toPlainString()));
        }
        List<String> lines = new ArrayList<>();
        for (Person p : listed) {
            String line = p.getName() + " " + then.getOrDefault(p.getId(), "") + " " + now.getOrDefault(p.getId(), "");
            lines.add(line.trim());
        }
        return lines;
    }

    /** The person's snapshot lines ("<day> <due-total>"), oldest first. */
    @Transactional(readOnly = true)
    public List<String> snapshotLinesOf(Long personId) {
        return snapshots.findByPersonIdOrderByIdAsc(personId).stream().map(PersonSnapshot::line).toList();
    }

    /** The users watching the person, in the order they started watching. */
    @Transactional(readOnly = true)
    public List<String> watchersOf(Long personId) {
        return watches.findByPersonIdOrderByIdAsc(personId).stream().map(PersonWatch::getUser).toList();
    }

    /** Toggles whether the user watches the person: starts watching when not, else stops. */
    @Transactional
    public Person toggleWatch(String sheetId, String user, Long id) {
        viewers.requireEditor(sheetId, user);
        String by = user.trim();
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, id));
        var existing = watches.findByPersonIdAndUser(person.getId(), by);
        if (existing.isPresent()) {
            watches.delete(existing.get());
            watches.flush();
            audit.change("PERSON_UNWATCHED", sheetId, by, "name=" + person.getName());
        } else {
            watches.saveAndFlush(new PersonWatch(sheetId, person.getId(), by));
            audit.change("PERSON_WATCHED", sheetId, by, "name=" + person.getName());
        }
        return person;
    }

    /** Refuses a name already used on the sheet by anyone other than the person `self`, or used as anyone's alias. */
    private void requireNameFree(String sheetId, String name, Long self) {
        people.findBySheetIdAndNameKey(sheetId, Person.keyOf(name))
                .filter(other -> !other.getId().equals(self))
                .ifPresent(other -> {
                    throw new DuplicatePersonNameException(sheetId, name.trim());
                });
        if (!people.findBySheetIdAndAliasKey(sheetId, Person.keyOf(name)).isEmpty()
                || keysElsewhereInTree(sheetId).contains(Person.keyOf(name))) {
            throw new DuplicatePersonNameException(sheetId, name.trim());
        }
    }

    /** The other sheets of the sheet's tree, among the sheets that exist: its ancestors, and its
     *  descendants and theirs. */
    private java.util.Set<String> treeOthers(String sheetId) {
        java.util.Set<String> tree = new java.util.LinkedHashSet<>();
        tree.add(sheetId);
        for (String id = sheets.findById(sheetId).map(net.officefloor.hq.app.sheet.Sheet::getParentId).orElse(null);
                id != null && sheets.existsById(id) && tree.add(id);
                id = sheets.findById(id).map(net.officefloor.hq.app.sheet.Sheet::getParentId).orElse(null)) {
        }
        java.util.Deque<String> pending = new java.util.ArrayDeque<>(List.of(sheetId));
        java.util.Set<String> visited = new java.util.HashSet<>(List.of(sheetId));
        while (!pending.isEmpty()) {
            for (var child : sheets.findByParentIdOrderByIdAsc(pending.pop())) {
                if (visited.add(child.getId())) {
                    tree.add(child.getId());
                    pending.add(child.getId());
                }
            }
        }
        tree.remove(sheetId);
        return tree;
    }

    /** Every name and alias key used on the other sheets of the sheet's tree. */
    private java.util.Set<String> keysElsewhereInTree(String sheetId) {
        java.util.Set<String> others = treeOthers(sheetId);
        java.util.Set<String> keys = new java.util.HashSet<>();
        if (!others.isEmpty()) {
            people.findBySheetIdIn(others).forEach(p -> keys.addAll(p.keys()));
        }
        return keys;
    }

    /** The ids of the sheet's people whose name or an alias is used as a name or alias on another
     *  sheet of its tree. */
    @Transactional(readOnly = true)
    public java.util.Set<Long> clashing(String sheetId) {
        java.util.Set<String> elsewhere = keysElsewhereInTree(sheetId);
        java.util.Set<Long> ids = new java.util.HashSet<>();
        if (!elsewhere.isEmpty()) {
            for (Person p : people.findBySheetIdOrderByListPositionAscIdAsc(sheetId)) {
                if (p.keys().stream().anyMatch(elsewhere::contains)) {
                    ids.add(p.getId());
                }
            }
        }
        return ids;
    }

    /** Adds an alias to the person; refused when blank, or equal (as names are compared) to any name or
     *  alias on the sheet or on another sheet of its tree. */
    @Transactional
    public Person addAlias(String sheetId, String user, Long id, String alias) {
        viewers.requireEditor(sheetId, user);
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, id));
        if (alias == null || alias.isBlank()) {
            throw new InvalidAliasException("An alias may not be blank.");
        }
        String key = Person.keyOf(alias);
        if (people.findBySheetIdAndNameKey(sheetId, key).isPresent()
                || !people.findBySheetIdAndAliasKey(sheetId, key).isEmpty()
                || keysElsewhereInTree(sheetId).contains(key)) {
            throw new InvalidAliasException("The name " + alias.trim() + " is already in use on the sheet.");
        }
        person.addAlias(alias);
        people.flush();
        audit.change("PERSON_ALIAS_ADDED", sheetId, user, "name=" + person.getName(), "alias=" + alias.trim());
        return person;
    }

    /** Keeps each of the person's tags among the sheet's tags ever used. */
    private void noteTags(String sheetId, Person person) {
        for (String tag : person.getTags()) {
            if (!sheetTags.existsBySheetIdAndTag(sheetId, tag)) {
                sheetTags.saveAndFlush(new SheetTag(sheetId, tag));
            }
        }
    }

    /** Refuses a contact already given to anyone on the sheet other than the person `self`; blank is none. */
    private void requireContactFree(String sheetId, String contact, Long self) {
        String key = Person.contactOf(contact);
        if (key == null) {
            return;
        }
        if (people.findBySheetIdAndContact(sheetId, key).stream().anyMatch(other -> !other.getId().equals(self))) {
            throw new DuplicateContactException(sheetId, key);
        }
    }

    private void requireSheet(String sheetId) {
        if (!sheets.existsById(sheetId)) {
            throw new SheetNotFoundException(sheetId);
        }
    }
}
