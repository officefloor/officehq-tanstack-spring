package net.officefloor.hq.app.person;

import java.time.LocalDate;
import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** The people kept on each sheet. */
@Service
public class PersonService {

    private final PersonRepository people;
    private final SheetService sheets;
    private final Audit audit;
    private final RollupService rollup;
    private final net.officefloor.hq.app.claim.SheetTagService sheetTags;
    private final PersonSnapshotRepository snapshotRepository;
    private final net.officefloor.hq.app.role.RoleService roles;

    public PersonService(PersonRepository people, SheetService sheets, Audit audit, RollupService rollup,
            net.officefloor.hq.app.claim.SheetTagService sheetTags, PersonSnapshotRepository snapshotRepository,
            net.officefloor.hq.app.role.RoleService roles) {
        this.roles = roles;
        this.snapshotRepository = snapshotRepository;
        this.sheetTags = sheetTags;
        this.rollup = rollup;
        this.people = people;
        this.sheets = sheets;
        this.audit = audit;
    }

    /** The sheet's today: the day whose grade the list shows. */
    public LocalDate today(String sheetId) {
        return sheets.today(sheetId);
    }

    @Transactional(readOnly = true)
    public List<Person> list(String sheetId) {
        return people.findBySheetIdOrderByPositionAscIdAsc(sheetId);
    }

    /** The sheet's snapshot lines by person, each person's oldest first; with {@code before} set,
     *  only those of days left before it. */
    @Transactional(readOnly = true)
    public java.util.Map<Long, List<PersonController.SnapshotView>> snapshots(String sheetId,
            java.time.LocalDate before) {
        java.util.Map<Long, List<PersonController.SnapshotView>> out = new java.util.HashMap<>();
        for (PersonSnapshot s : snapshotRepository.findBySheetIdOrderByIdAsc(sheetId)) {
            if (before == null || (s.getDay().isBefore(before) && !s.getTakenOn().isAfter(before))) {
                out.computeIfAbsent(s.getPersonId(), k -> new java.util.ArrayList<>())
                        .add(new PersonController.SnapshotView(s.getDay(), s.getDueTotal()));
            }
        }
        return out;
    }

    @Transactional
    public Person add(String sheetId, String user, String name, String grade, Integer terms,
            String contact) {
        return add(sheetId, user, name, grade, terms, contact, null);
    }

    /** Add a person, as above, carrying {@code tags} (comma separated; normalised as a claim's tags). */
    @Transactional
    public Person add(String sheetId, String user, String name, String grade, Integer terms,
            String contact, String tags) {
        return add(sheetId, user, name, grade, terms, null, contact, tags);
    }

    /** Add a person, as above; with {@code termsFrom} their terms are recorded from that date
     *  (none of their own before it), else from the beginning of time. */
    @Transactional
    public Person add(String sheetId, String user, String name, String grade, Integer terms,
            LocalDate termsFrom, String contact, String tags) {
        sheets.requireWriter(sheetId, user);
        sheets.load(sheetId, user);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        String trimmed = name.trim();
        requireUnique(sheetId, trimmed, -1L);
        requireFreeInTree(sheetId, List.of(trimmed), -1L);
        String key = contactKey(contact);
        requireUniqueContact(sheetId, key, -1L);
        requireNotRetired(sheetId, grade);
        Person person = new Person(sheetId, trimmed, grade);
        if (termsFrom != null) {
            if (terms != null) {
                person.setTermsFrom(termsFrom, terms);
            }
        } else {
            person.setTerms(terms);
        }
        Integer shown = person.termsOn(sheets.today(sheetId));
        person.setContact(key);
        person.setTags(net.officefloor.hq.app.claim.ClaimService.tagsOf(tags));
        person.setPosition(people.nextPosition(sheetId));
        Person saved = people.saveAndFlush(person);
        recordTags(sheetId, saved.getTags());
        audit("PERSON_ADDED", sheetId, user, saved, (shown == null ? "" : " terms=" + shown)
                + (key == null ? "" : " contact=" + key));
        rollup.recordChanges(sheetId, user, before);
        return saved;
    }

    @Transactional
    public Person update(String sheetId, String user, long id, Long version, String name, String grade,
            LocalDate gradeFrom, Integer terms, String contact) {
        return update(sheetId, user, id, version, name, grade, gradeFrom, terms, contact, null);
    }

    /** Save a person, as above; {@code tags} replaces their tags (blank clears them), null keeps them. */
    @Transactional
    public Person update(String sheetId, String user, long id, Long version, String name, String grade,
            LocalDate gradeFrom, Integer terms, String contact, String tags) {
        return update(sheetId, user, id, version, name, grade, gradeFrom, terms, null, contact, tags);
    }

    /** Save a person, as above: with {@code termsFrom} the terms (null: none) are recorded from that
     *  date, keeping those already recorded (replacing any from that same date); without it they are
     *  recorded from the beginning of time. */
    @Transactional
    public Person update(String sheetId, String user, long id, Long version, String name, String grade,
            LocalDate gradeFrom, Integer terms, LocalDate termsFrom, String contact, String tags) {
        sheets.requireWriter(sheetId, user);
        Person person = people.findForUpdateByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        if (version == null || version != person.getVersion()) {
            throw new ResponseStatusException(HttpStatus.PRECONDITION_FAILED,
                    "Someone else saved this person since it was loaded");
        }
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        String trimmed = name.trim();
        requireUnique(sheetId, trimmed, id);
        // A person clashing with the tree may only be saved once the save renames them clear of it
        // (and none of their aliases clashes).
        java.util.List<String> names = new java.util.ArrayList<>(person.getAliases());
        names.add(trimmed);
        requireFreeInTree(sheetId, names, id);
        String key = contactKey(contact);
        requireUniqueContact(sheetId, key, id);
        person.setName(trimmed);
        LocalDate today = sheets.today(sheetId);
        // A save leaving the grade as the row showed it, with no from-date, records nothing.
        if (gradeFrom != null || !grade.equals(person.gradeOn(today))) {
            requireNotRetired(sheetId, grade);
            person.setGradeFrom(gradeFrom != null ? gradeFrom : today, grade);
        }
        // Terms that change what the person had recorded are audited with the terms in force on the
        // sheet's today (blank when none).
        boolean termsChanged;
        if (termsFrom != null) {
            termsChanged = person.datedTerms().stream().noneMatch(t -> t.getFromDate().equals(termsFrom)
                    && java.util.Objects.equals(t.getTerms(), terms));
            if (termsChanged) {
                person.setTermsFrom(termsFrom, terms);
            }
        } else {
            // Terms given without a from-date differ when they differ from those recorded from the
            // beginning of time, or from those in force on the sheet's today.
            termsChanged = !java.util.Objects.equals(person.getTerms(), terms)
                    || !java.util.Objects.equals(person.termsOn(today), terms);
            person.setTerms(terms);
        }
        Integer inForce = person.termsOn(today);
        String termsChange = termsChanged ? " terms=" + (inForce == null ? "" : inForce) : "";
        // A contact the form gave differing from the one stored is recorded (blank when cleared).
        String contactChange = java.util.Objects.equals(person.getContact(), key) ? ""
                : " contact=" + (key == null ? "" : key);
        person.setContact(key);
        if (tags != null) {
            person.setTags(net.officefloor.hq.app.claim.ClaimService.tagsOf(tags));
        }
        Person saved = people.saveAndFlush(person);
        recordTags(sheetId, saved.getTags());
        audit("PERSON_EDITED", sheetId, user, saved, termsChange + contactChange);
        rollup.recordChanges(sheetId, user, before);
        return saved;
    }

    /** Every grade record of a person on one grade becomes another, whatever its date (a grade
     *  merge, retroactive): nothing is audited here, the caller records the figures that moved. */
    @Transactional
    public void regrade(String sheetId, long id, String from, String into) {
        Person person = people.findForUpdateByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        if (person.regrade(from, into)) {
            people.saveAndFlush(person);
        }
    }

    /** Give a person a grade from the sheet's today, keeping everything else they have: saved as
     *  the person form would (PERSON_EDITED, then the figures that moved). */
    @Transactional
    public Person setGrade(String sheetId, String user, long id, Long version, String grade) {
        sheets.requireWriter(sheetId, user);
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        return update(sheetId, user, id, version, person.getName(), grade, null, person.getTerms(),
                person.getContact(), null);
    }

    /** Swap a person with the one above (up) or below (down) in the list: PERSON_MOVED with their
     *  new position (counting from 1). The top person cannot move up nor the bottom one down. */
    @Transactional
    public Person move(String sheetId, String user, long id, String direction) {
        sheets.lock(sheetId, user);
        List<Person> listed = people.findBySheetIdOrderByPositionAscIdAsc(sheetId);
        int at = -1;
        for (int i = 0; i < listed.size(); i++) {
            if (listed.get(i).getId() == id) {
                at = i;
            }
        }
        if (at < 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person");
        }
        int to;
        if ("up".equals(direction)) {
            to = at - 1;
        } else if ("down".equals(direction)) {
            to = at + 1;
        } else {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Move up or down");
        }
        if (to < 0 || to >= listed.size()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "That person cannot move that way");
        }
        Person person = listed.get(at);
        Person other = listed.get(to);
        // Positions may tie (equal positions fall back to the order added): give each its own place.
        long[] places = new long[listed.size()];
        boolean distinct = true;
        for (int i = 0; i < listed.size(); i++) {
            places[i] = listed.get(i).getPosition();
            if (i > 0 && places[i] <= places[i - 1]) {
                distinct = false;
            }
        }
        if (!distinct) {
            for (int i = 0; i < listed.size(); i++) {
                listed.get(i).setPosition(i + 1);
            }
        }
        long mine = person.getPosition();
        person.setPosition(other.getPosition());
        other.setPosition(mine);
        people.saveAllAndFlush(listed);
        audit.recordOnCommit("PERSON_MOVED sheet=" + sheetId + " by=" + user
                + " name=" + person.getName() + " position=" + (to + 1));
        return person;
    }

    /** Give a person an alias: trimmed, never blank, and never equal (ignoring case) to any name or
     *  alias on the sheet. */
    @Transactional
    public Person addAlias(String sheetId, String user, long id, String alias) {
        sheets.lock(sheetId, user);
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        String trimmed = alias == null ? "" : alias.trim();
        if (trimmed.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "An alias cannot be blank");
        }
        if (trimmed.length() > 200) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "An alias is too long");
        }
        if (people.findBySheetIdAndNameOrAlias(sheetId, trimmed).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "That name is already in use");
        }
        requireFreeInTree(sheetId, List.of(trimmed), id);
        person.addAlias(trimmed);
        Person saved = people.saveAndFlush(person);
        audit.recordOnCommit("PERSON_ALIAS_ADDED sheet=" + sheetId + " by=" + user
                + " name=" + saved.getName() + " alias=" + trimmed);
        return saved;
    }

    /** Retire a person from a date (a missing date takes the sheet's today): PERSON_RETIRED, then
     *  the figures that moved. */
    @Transactional
    public Person retire(String sheetId, String user, long id, LocalDate from) {
        sheets.lock(sheetId, user);
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        LocalDate day = from != null ? from : sheets.today(sheetId);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        person.setRetiredFrom(day);
        Person saved = people.saveAndFlush(person);
        audit.recordOnCommit("PERSON_RETIRED sheet=" + sheetId + " by=" + user
                + " name=" + saved.getName() + " from=" + day);
        rollup.recordChanges(sheetId, user, before);
        return saved;
    }

    /** Unretire a retired person on the sheet's today: the retirement is kept as a past one, from
     *  its from-date to today; PERSON_UNRETIRED, then the figures that moved. Anyone not retired is
     *  refused. */
    @Transactional
    public Person unretire(String sheetId, String user, long id) {
        sheets.lock(sheetId, user);
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        if (!person.isRetired()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "That person is not retired");
        }
        LocalDate today = sheets.today(sheetId);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        person.unretire(today);
        Person saved = people.saveAndFlush(person);
        audit.recordOnCommit("PERSON_UNRETIRED sheet=" + sheetId + " by=" + user
                + " name=" + saved.getName() + " on=" + today);
        rollup.recordChanges(sheetId, user, before);
        return saved;
    }

    /** Put a person on hold from a date (a missing date takes the sheet's today) to an optional
     *  to-date: PERSON_HELD, then the figures that moved. A to-date before the from-date is refused. */
    @Transactional
    public Person hold(String sheetId, String user, long id, LocalDate from, LocalDate to) {
        sheets.lock(sheetId, user);
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        LocalDate day = from != null ? from : sheets.today(sheetId);
        if (to != null && to.isBefore(day)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A hold cannot end before it starts");
        }
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        person.addHold(new PersonHold(day, to));
        Person saved = people.saveAndFlush(person);
        audit.recordOnCommit("PERSON_HELD sheet=" + sheetId + " by=" + user
                + " name=" + saved.getName() + " from=" + day);
        rollup.recordChanges(sheetId, user, before);
        return saved;
    }

    /** A steward flags a person with a reason until a date (a missing date takes the sheet's
     *  today): PERSON_FLAGGED. Anyone else, or a blank reason, is refused. */
    @Transactional
    public Person flag(String sheetId, String user, long id, String reason, LocalDate until) {
        sheets.lock(sheetId, user);
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        if (roles.roleOf(sheetId, user) != net.officefloor.hq.app.role.Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only a steward can flag a person");
        }
        String trimmed = reason == null ? "" : reason.trim();
        if (trimmed.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A flag needs a reason");
        }
        LocalDate day = until != null ? until : sheets.today(sheetId);
        person.flag(trimmed, day);
        Person saved = people.saveAndFlush(person);
        audit.recordOnCommit("PERSON_FLAGGED sheet=" + sheetId + " by=" + user
                + " name=" + saved.getName() + " reason=" + trimmed + " until=" + day);
        return saved;
    }

    /** Set the person's approver (blank: none): that user may approve or reject the person's
     *  PENDING claims as a steward may. APPROVER_SET. A viewer is refused. */
    @Transactional
    public Person setApprover(String sheetId, String user, long id, String approver) {
        sheets.lock(sheetId, user);
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        if (roles.roleOf(sheetId, user) == net.officefloor.hq.app.role.Role.VIEWER) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "A viewer cannot set an approver");
        }
        String name = approver == null ? "" : approver.trim();
        if (name.contains(" ")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "An approver is a single user name");
        }
        person.setApprover(name);
        Person saved = people.saveAndFlush(person);
        audit.recordOnCommit("APPROVER_SET sheet=" + sheetId + " by=" + user
                + " name=" + saved.getName() + " user=" + name);
        return saved;
    }

    /** The names and aliases (lower-cased) used by the people on the other sheets of the sheet's
     *  tree (its ancestors and every sheet below any of them), leaving out one person (-1: none). */
    @Transactional(readOnly = true)
    public java.util.Set<String> treeNames(String sheetId, long exceptId) {
        java.util.Set<String> others = new java.util.LinkedHashSet<>(sheets.tree(sheetId));
        others.remove(sheetId);
        java.util.Set<String> out = new java.util.HashSet<>();
        if (others.isEmpty()) {
            return out;
        }
        for (Person p : people.findBySheetIdIn(others)) {
            if (p.getId() == exceptId) {
                continue;
            }
            out.add(nameKey(p.getName()));
            p.getAliases().forEach(a -> out.add(nameKey(a)));
        }
        return out;
    }

    /** Whether the person's name or any alias is in the given (lower-cased) names. */
    public static boolean clashes(Person person, java.util.Set<String> names) {
        if (names.isEmpty()) {
            return false;
        }
        return names.contains(nameKey(person.getName()))
                || person.getAliases().stream().anyMatch(a -> names.contains(nameKey(a)));
    }

    /** Refuses names any other sheet of the sheet's tree already uses as a name or alias. */
    public void requireFreeInTree(String sheetId, java.util.Collection<String> names, long exceptId) {
        java.util.Set<String> used = treeNames(sheetId, exceptId);
        for (String n : names) {
            if (used.contains(nameKey(n))) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "That name is already in use in the sheet's tree");
            }
        }
    }

    private static String nameKey(String name) {
        return name.trim().toLowerCase(java.util.Locale.ROOT);
    }

    private void audit(String event, String sheetId, String user, Person person, String extra) {
        audit.recordOnCommit(event + " sheet=" + sheetId + " by=" + user
                + " name=" + person.getName() + " grade=" + person.gradeOn(sheets.today(sheetId)) + extra);
    }

    /** Remember each of the person's tags as used on the sheet. */
    private void recordTags(String sheetId, String tags) {
        if (tags != null) {
            for (String tag : tags.split(",")) {
                sheetTags.record(sheetId, tag);
            }
        }
    }

    /** A contact as stored: trimmed and lower-cased; blank (or none) is null. */
    private static String contactKey(String contact) {
        if (contact == null || contact.isBlank()) {
            return null;
        }
        return contact.trim().toLowerCase(java.util.Locale.ROOT);
    }

    /** Refuses a grade retired on the sheet: it cannot be chosen for a new person or in an edit. */
    private void requireNotRetired(String sheetId, String grade) {
        sheets.requireGrade(sheetId, grade);
        if (sheets.isGradeRetired(sheetId, grade)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Grade " + grade + " is retired");
        }
    }

    /** Refuses a contact already held by another person on the sheet. */
    private void requireUniqueContact(String sheetId, String contact, long exceptId) {
        if (contact != null && people.existsBySheetIdAndContactAndIdNot(sheetId, contact, exceptId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "That contact is already in use");
        }
    }

    /** Refuses a name already used by another person on the sheet (ignoring case). */
    private void requireUnique(String sheetId, String name, long exceptId) {
        if (people.existsBySheetIdAndNameIgnoreCaseAndIdNot(sheetId, name, exceptId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "That name is already in use");
        }
        if (!people.findBySheetIdAndAlias(sheetId, name).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "That name is already an alias");
        }
    }
}
