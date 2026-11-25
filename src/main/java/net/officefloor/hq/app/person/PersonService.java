package net.officefloor.hq.app.person;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import net.officefloor.hq.app.statement.Statement;
import net.officefloor.hq.app.statement.StatementRepository;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.claim.ClaimService;
import net.officefloor.hq.app.claim.SheetTag;
import net.officefloor.hq.app.claim.SheetTagRepository;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class PersonService {

    private final PersonRepository people;
    private final SheetService sheets;
    private final StatementRepository statements;
    private final Audit audit;
    private final RollupService rollup;
    private final PatronRepository patrons;
    private final PersonWatchRepository watches;
    private final PersonAliasRepository aliases;
    private final SheetTagRepository sheetTags;
    private final net.officefloor.hq.app.role.RoleService roles;
    private final net.officefloor.hq.app.grade.GradeService grades;

    public PersonService(PersonRepository people, StatementRepository statements, SheetService sheets, Audit audit,
            RollupService rollup, PatronRepository patrons, PersonWatchRepository watches,
            PersonAliasRepository aliases, SheetTagRepository sheetTags, net.officefloor.hq.app.role.RoleService roles,
            net.officefloor.hq.app.grade.GradeService grades) {
        this.grades = grades;
        this.roles = roles;
        this.sheetTags = sheetTags;
        this.people = people;
        this.aliases = aliases;
        this.watches = watches;
        this.patrons = patrons;
        this.statements = statements;
        this.sheets = sheets;
        this.audit = audit;
        this.rollup = rollup;
    }

    @Transactional
    public List<Person> list(String sheetId, String user) {
        sheets.load(sheetId, user);
        return people.findBySheetIdOrderByPositionAscIdAsc(sheetId);
    }

    /** How many statements were taken for a person, and the last one (null when none). */
    public record Statements(int count, Statement last, List<Statement> all) {
        public static final Statements NONE = new Statements(0, null, List.of());
    }

    /** The statements taken on the sheet, by person id. */
    @Transactional
    public Map<Long, Statements> statements(String sheetId, String user) {
        sheets.load(sheetId, user);
        Map<Long, Statements> byPerson = new HashMap<>();
        Map<Long, List<Statement>> taken = new HashMap<>();
        for (Statement s : statements.findBySheetIdOrderByIdAsc(sheetId)) {
            taken.computeIfAbsent(s.getPersonId(), k -> new ArrayList<>()).add(s);
        }
        taken.forEach((id, list) -> byPerson.put(id, new Statements(list.size(), Statement.last(list).orElse(null), List.copyOf(list))));
        return byPerson;
    }

    /** The patrons each person on the sheet has named (their ids, in the order named), by person id. */
    @Transactional
    public Map<Long, List<Long>> patrons(String sheetId, String user) {
        sheets.load(sheetId, user);
        Map<Long, List<Long>> byPerson = new HashMap<>();
        for (Patron p : patrons.findBySheetIdOrderByIdAsc(sheetId)) {
            byPerson.computeIfAbsent(p.getPersonId(), k -> new ArrayList<>()).add(p.getPatronId());
        }
        return byPerson;
    }

    /** The aliases each person on the sheet goes by, by person id. */
    @Transactional
    public Map<Long, List<String>> aliases(String sheetId, String user) {
        sheets.load(sheetId, user);
        Map<Long, List<String>> byPerson = new HashMap<>();
        for (PersonAlias a : aliases.findBySheetIdOrderByIdAsc(sheetId)) {
            byPerson.computeIfAbsent(a.getPersonId(), k -> new ArrayList<>()).add(a.getAlias());
        }
        return byPerson;
    }

    /** The person on the sheet the typed text names: by their name, or else by one of their aliases
     *  (trimmed, ignoring case, as names are compared). */
    @Transactional
    public Optional<Person> findByNameOrAlias(String sheetId, String text) {
        String trimmed = text.strip();
        Optional<Person> byName = people.findFirstBySheetIdAndNameIgnoreCase(sheetId, trimmed);
        if (byName.isPresent()) {
            return byName;
        }
        return aliases.findFirstBySheetIdAndAliasIgnoreCase(sheetId, trimmed)
                .flatMap(a -> people.findByIdAndSheetId(a.getPersonId(), sheetId));
    }

    /** Gives the person another name they go by. A blank alias is refused (400); one equal, as names
     *  are compared, to any name or alias on the sheet is refused (409); either writes nothing. */
    @Transactional
    public Person addAlias(String sheetId, String user, long id, String alias) {
        sheets.lock(sheetId, user);
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        String trimmed = alias == null ? "" : alias.strip();
        if (trimmed.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "an alias is required");
        }
        if (people.existsBySheetIdAndNameIgnoreCase(sheetId, trimmed)
                || aliases.existsBySheetIdAndAliasIgnoreCase(sheetId, trimmed)
                || usedInTree(sheetId, trimmed)) {
            throw nameInUse();
        }
        try {
            aliases.saveAndFlush(new PersonAlias(sheetId, person.getId(), trimmed));
        } catch (DataIntegrityViolationException e) {
            throw nameInUse();
        }
        audit.recordChange("PERSON_ALIAS_ADDED sheet=" + sheetId + " by=" + user
                + " name=" + person.getName() + " alias=" + trimmed);
        return person;
    }

    /** Whether the (trimmed) text is a name or alias on any other sheet of the sheet's tree (its
     *  ancestors and descendants), ignoring case. */
    @Transactional(readOnly = true)
    public boolean usedInTree(String sheetId, String text) {
        return usedIn(sheets.tree(sheetId), text);
    }

    private boolean usedIn(Set<String> tree, String text) {
        return !tree.isEmpty() && (people.existsBySheetIdInAndNameIgnoreCase(tree, text)
                || aliases.existsBySheetIdInAndAliasIgnoreCase(tree, text));
    }

    /** The ids of the people on the sheet whose name or one of whose aliases is a name or alias on
     *  another sheet of its tree (ignoring case). */
    @Transactional
    public Set<Long> clashing(String sheetId, String user) {
        sheets.load(sheetId, user);
        Set<String> tree = sheets.tree(sheetId);
        Set<Long> ids = new HashSet<>();
        if (tree.isEmpty()) {
            return ids;
        }
        Set<String> used = new HashSet<>();
        people.findBySheetIdIn(tree).forEach(p -> used.add(key(p.getName())));
        aliases.findBySheetIdIn(tree).forEach(a -> used.add(key(a.getAlias())));
        for (Person p : people.findBySheetIdOrderByPositionAscIdAsc(sheetId)) {
            if (used.contains(key(p.getName()))) {
                ids.add(p.getId());
            }
        }
        for (PersonAlias a : aliases.findBySheetIdOrderByIdAsc(sheetId)) {
            if (used.contains(key(a.getAlias()))) {
                ids.add(a.getPersonId());
            }
        }
        return ids;
    }

    private static String key(String name) {
        return name.strip().toUpperCase(java.util.Locale.ROOT);
    }

    /** The ids of the people on the sheet the user watches. */
    @Transactional
    public Set<Long> watched(String sheetId, String user) {
        sheets.load(sheetId, user);
        Set<Long> ids = new HashSet<>();
        for (PersonWatch w : watches.findBySheetIdAndUserName(sheetId, user)) {
            ids.add(w.getPersonId());
        }
        return ids;
    }

    /** Starts (on) or stops the user watching the person. Asking for the state already held changes
     *  and records nothing. */
    @Transactional
    public Person watch(String sheetId, String user, long id, boolean on) {
        sheets.lock(sheetId, user);
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        Optional<PersonWatch> current = watches.findByPersonIdAndUserName(person.getId(), user);
        if (on && current.isEmpty()) {
            try {
                watches.saveAndFlush(new PersonWatch(sheetId, person.getId(), user));
            } catch (DataIntegrityViolationException e) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "already watching");
            }
            audit.recordChange("PERSON_WATCHED sheet=" + sheetId + " by=" + user + " name=" + person.getName());
        } else if (!on && current.isPresent()) {
            watches.delete(current.get());
            watches.flush();
            audit.recordChange("PERSON_UNWATCHED sheet=" + sheetId + " by=" + user + " name=" + person.getName());
        }
        return person;
    }

    /** Names another person on the sheet as the person's patron: never themselves, never one
     *  already named (both refused with 409, writing nothing). */
    @Transactional
    public Person addPatron(String sheetId, String user, long id, long patronId) {
        sheets.lock(sheetId, user);
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        Person patron = people.findByIdAndSheetId(patronId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such patron"));
        if (person.getId().equals(patron.getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a person cannot be their own patron");
        }
        if (patrons.existsByPersonIdAndPatronId(person.getId(), patron.getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "already a patron");
        }
        try {
            patrons.saveAndFlush(new Patron(sheetId, person.getId(), patron.getId()));
        } catch (DataIntegrityViolationException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "already a patron");
        }
        audit.recordChange("PATRON_ADDED sheet=" + sheetId + " by=" + user
                + " name=" + person.getName() + " patron=" + patron.getName());
        return person;
    }

    @Transactional
    public Person add(String sheetId, String user, String name, String grade, Integer terms) {
        return add(sheetId, user, name, grade, terms, null);
    }

    /** Adds a person; a contact (blank: none) already on the sheet is refused (409), writing nothing. */
    @Transactional
    public Person add(String sheetId, String user, String name, String grade, Integer terms, String contact) {
        return add(sheetId, user, name, grade, terms, contact, null);
    }

    /** Adds a person with tags (comma separated; each trimmed and lower-cased, repeats dropped). */
    @Transactional
    public Person add(String sheetId, String user, String name, String grade, Integer terms, String contact,
            String tags) {
        LocalDate today = sheets.load(sheetId, user).getToday();
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        String trimmed = name.strip();
        if (people.existsBySheetIdAndNameIgnoreCase(sheetId, trimmed)
                || aliases.existsBySheetIdAndAliasIgnoreCase(sheetId, trimmed)
                || usedInTree(sheetId, trimmed)) {
            throw nameInUse();
        }
        String key = contactKey(contact);
        if (key != null && people.existsBySheetIdAndContact(sheetId, key)) {
            throw contactInUse();
        }
        // A retired grade cannot be chosen for a new person.
        grades.requireNotRetired(sheetId, grade);
        Person person = new Person(sheetId, trimmed, grade, today);
        person.setTerms(terms);
        person.setContact(key);
        person.setTags(ClaimService.tagsKey(tags));
        recordTagsUsed(sheetId, person.getTags());
        person.setPosition(people.maxPosition(sheetId) + 1);
        Person saved = save(person);
        audit.recordChange(entry("PERSON_ADDED", sheetId, user, saved, today)
                + (terms != null ? " terms=" + terms : "")
                + (key != null ? " contact=" + key : ""));
        rollup.recordMoves(sheetId, user, before);
        return saved;
    }

    /** Saves the person's name and own terms (null: none), and records the grade from the from-date (blank: the sheet's today),
     *  keeping the grades already recorded; a grade left as in force on the sheet's today with a
     *  blank from-date records nothing. */
    @Transactional
    public Person update(String sheetId, String user, long id, String name, String grade, LocalDate gradeFrom,
            Integer terms, String contact, Long version) {
        return update(sheetId, user, id, name, grade, gradeFrom, terms, contact, null, version);
    }

    /** As {@link #update}, also saving the person's tags (null leaves them as they are). */
    @Transactional
    public Person update(String sheetId, String user, long id, String name, String grade, LocalDate gradeFrom,
            Integer terms, String contact, String tags, Long version) {
        return update(sheetId, user, id, name, grade, gradeFrom, terms, null, contact, tags, version);
    }

    /** As {@link #update}, with the terms recorded from a from-date: given, the terms (null: none)
     *  are recorded from it, keeping those already recorded (replacing any for that same from-date);
     *  blank, they are the person's terms from the beginning of time, except that terms left as in
     *  force on the sheet's today record nothing. */
    @Transactional
    public Person update(String sheetId, String user, long id, String name, String grade, LocalDate gradeFrom,
            Integer terms, LocalDate termsFrom, String contact, String tags, Long version) {
        LocalDate today = sheets.load(sheetId, user).getToday();
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        if (version != null && version != person.getVersion()) {
            throw staleEdit();
        }
        String trimmed = name.strip();
        if (people.existsBySheetIdAndNameIgnoreCaseAndIdNot(sheetId, trimmed, id)
                || aliases.existsBySheetIdAndAliasIgnoreCase(sheetId, trimmed)) {
            throw nameInUse();
        }
        // A person whose name or aliases clash across the sheet's tree may only be saved with a
        // name that does not clash, and only while none of their aliases clashes.
        Set<String> tree = sheets.tree(sheetId);
        if (!tree.isEmpty()) {
            if (usedIn(tree, trimmed)) {
                throw nameInUse();
            }
            for (PersonAlias a : aliases.findBySheetIdOrderByIdAsc(sheetId)) {
                if (a.getPersonId().equals(person.getId()) && usedIn(tree, a.getAlias().strip())) {
                    throw nameInUse();
                }
            }
        }
        String key = contactKey(contact);
        if (key != null && people.existsBySheetIdAndContactAndIdNot(sheetId, key, id)) {
            throw contactInUse();
        }
        String contactBefore = person.getContact();
        person.setContact(key);
        if (tags != null) {
            person.setTags(ClaimService.tagsKey(tags));
            recordTagsUsed(sheetId, person.getTags());
        }
        person.setName(trimmed);
        boolean termsChanged;
        if (termsFrom != null) {
            termsChanged = person.setTermsFrom(terms, termsFrom);
        } else if (Objects.equals(terms, person.termsOn(today))) {
            termsChanged = false;
        } else {
            // The terms asked for differ from those in force: the edit is about the terms, so its
            // audit line carries them (the terms in force once saved), even when the person's own
            // undated terms were already these.
            termsChanged = true;
            person.setTerms(terms);
        }
        if (gradeFrom != null || !grade.equals(person.gradeOn(today))) {
            // Choosing a grade (a from-date given, or a grade other than the one in force) may not
            // choose a retired one; leaving a retired grade as it is keeps it.
            grades.requireNotRetired(sheetId, grade);
            person.setGradeFrom(grade, gradeFrom != null ? gradeFrom : today, today);
        }
        Person saved = save(person);
        audit.recordChange(entry("PERSON_EDITED", sheetId, user, saved, today)
                + (termsChanged ? " terms=" + (saved.termsOn(today) == null ? "" : saved.termsOn(today)) : "")
                + (Objects.equals(contactBefore, key) ? "" : " contact=" + (key == null ? "" : key)));
        rollup.recordMoves(sheetId, user, before);
        return saved;
    }

    /** Records the grade from the sheet's today, keeping the person's name, terms, contact and tags,
     *  exactly as the person form would (refused as a stale edit when the version given is not the
     *  person's current one). */
    @Transactional
    public Person grade(String sheetId, String user, long id, String grade, Long version) {
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        return update(sheetId, user, id, person.getName(), grade, null, person.getTerms(), person.getContact(),
                null, version);
    }

    /** A grade merge made retroactive: every grade record of the person on {@code from} becomes
     *  {@code into}, so every claim of theirs, whatever its date, takes the other grade. Writes no
     *  audit line of its own. */
    @Transactional
    public Person regradeAll(String sheetId, long id, String from, String into) {
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        if (!person.regradeAll(from, into)) {
            return person;
        }
        return save(person);
    }

    /** Retires the person from a date (blank takes the sheet's today). From the day the sheet's
     *  today reaches it, their OPEN and PENDING claims not bound by a statement leave the live totals. */
    @Transactional
    public Person retire(String sheetId, String user, long id, LocalDate date) {
        LocalDate today = sheets.lock(sheetId, user).getToday();
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        LocalDate from = date != null ? date : today;
        person.setRetiredFrom(from, today);
        Person saved = save(person);
        audit.recordChange("PERSON_RETIRED sheet=" + sheetId + " by=" + user
                + " name=" + saved.getName() + " from=" + from);
        rollup.recordMoves(sheetId, user, before);
        return saved;
    }

    /** Unretires a retired person on the sheet's today: they are no longer retired, and their
     *  retirement is kept as a past one, from its date to today. Anyone not retired is refused
     *  (409), writing nothing. */
    @Transactional
    public Person unretire(String sheetId, String user, long id) {
        LocalDate today = sheets.lock(sheetId, user).getToday();
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        if (!person.isRetired()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the person is not retired");
        }
        person.unretire(today);
        Person saved = save(person);
        audit.recordChange("PERSON_UNRETIRED sheet=" + sheetId + " by=" + user
                + " name=" + saved.getName() + " on=" + today);
        rollup.recordMoves(sheetId, user, before);
        return saved;
    }

    /** Puts the person on hold from a date (blank: the sheet's today) to a date (blank: no end);
     *  their OPEN claims dated within it then count in no live total. A to-date before the
     *  from-date is refused (400), writing nothing. */
    @Transactional
    public Person hold(String sheetId, String user, long id, LocalDate from, LocalDate to) {
        LocalDate today = sheets.lock(sheetId, user).getToday();
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        LocalDate start = from != null ? from : today;
        if (to != null && to.isBefore(start)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a hold cannot end before it starts");
        }
        person.addHold(start, to, today);
        Person saved = save(person);
        audit.recordChange("PERSON_HELD sheet=" + sheetId + " by=" + user
                + " name=" + saved.getName() + " from=" + start);
        rollup.recordMoves(sheetId, user, before);
        return saved;
    }

    /** A steward flags the person with a reason until a date (blank: the sheet's today), replacing
     *  any earlier flag. Anyone else is refused (409) and a blank reason (400), writing nothing. */
    @Transactional
    public Person flag(String sheetId, String user, long id, String reason, LocalDate until) {
        LocalDate today = sheets.lock(sheetId, user).getToday();
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        if (!roles.isSteward(sheetId, user)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "only a steward may flag a person");
        }
        String trimmed = reason == null ? "" : reason.strip();
        if (trimmed.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a reason is required");
        }
        LocalDate last = until != null ? until : today;
        person.flag(trimmed, last);
        Person saved = save(person);
        audit.recordChange("PERSON_FLAGGED sheet=" + sheetId + " by=" + user
                + " name=" + saved.getName() + " reason=" + trimmed + " until=" + last);
        return saved;
    }

    /** Names the user who may approve or reject the person's PENDING claims as a steward may
     *  (blank: none), replacing any earlier one. */
    @Transactional
    public Person setApprover(String sheetId, String user, long id, String approver) {
        sheets.lock(sheetId, user);
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        String name = approver == null ? "" : approver.strip();
        person.setApprover(name.isEmpty() ? null : name);
        Person saved = save(person);
        audit.recordChange("APPROVER_SET sheet=" + sheetId + " by=" + user
                + " name=" + saved.getName() + " user=" + name);
        return saved;
    }

    /** Swaps the person with the one above (up) or below (down) them in the list. The top person
     *  cannot move up nor the bottom one down (409), writing nothing. Returns their new position,
     *  counting from 1. */
    @Transactional
    public int move(String sheetId, String user, long id, boolean up) {
        sheets.lock(sheetId, user);
        List<Person> list = people.findBySheetIdOrderByPositionAscIdAsc(sheetId);
        int at = -1;
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).getId().equals(id)) {
                at = i;
            }
        }
        if (at < 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person");
        }
        int other = up ? at - 1 : at + 1;
        if (other < 0 || other >= list.size()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    up ? "the top person cannot move up" : "the bottom person cannot move down");
        }
        String name = list.get(at).getName();
        java.util.Collections.swap(list, at, other);
        // Positions are renumbered 1..n in the new order (only the changed ones are written).
        List<long[]> changes = new java.util.ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).getPosition() != i + 1) {
                changes.add(new long[] {list.get(i).getId(), i + 1});
            }
        }
        for (long[] c : changes) {
            people.setPosition(c[0], (int) c[1]);
        }
        audit.recordChange("PERSON_MOVED sheet=" + sheetId + " by=" + user + " name=" + name
                + " position=" + (other + 1));
        return other + 1;
    }

    /** The person's audit line, with the grade in force on the sheet's today. */
    private static String entry(String event, String sheetId, String user, Person person, LocalDate today) {
        return event + " sheet=" + sheetId + " by=" + user
                + " name=" + person.getName() + " grade=" + person.gradeOn(today);
    }

    /** Saves the person; a name taken meanwhile by another request trips the store's unique key. */
    private Person save(Person person) {
        try {
            return people.saveAndFlush(person);
        } catch (ObjectOptimisticLockingFailureException e) {
            throw staleEdit();
        } catch (DataIntegrityViolationException e) {
            throw nameInUse();
        }
    }

    /** Someone else saved the person after the editor loaded them. */
    private static ResponseStatusException staleEdit() {
        return new ResponseStatusException(HttpStatus.PRECONDITION_FAILED, "the person was changed by someone else");
    }

    /** The contact as stored: trimmed and lower-cased; null when blank (none). */
    static String contactKey(String contact) {
        if (contact == null) {
            return null;
        }
        String key = contact.strip().toLowerCase(java.util.Locale.ROOT);
        return key.isEmpty() ? null : key;
    }

    private static ResponseStatusException contactInUse() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "contact already in use on this sheet");
    }

    private static ResponseStatusException nameInUse() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "name already in use on this sheet");
    }

    /** Keeps each of the tags as used on the sheet, so the sheet shows a total for it. */
    private void recordTagsUsed(String sheetId, String tags) {
        if (tags == null || tags.isEmpty()) {
            return;
        }
        for (String tag : tags.split(",")) {
            if (!sheetTags.existsBySheetIdAndTag(sheetId, tag)) {
                sheetTags.save(new SheetTag(sheetId, tag));
            }
        }
    }
}
