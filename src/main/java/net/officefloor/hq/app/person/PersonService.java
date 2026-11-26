package net.officefloor.hq.app.person;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.claim.SheetTag;
import net.officefloor.hq.app.claim.SheetTagRepository;
import net.officefloor.hq.app.grade.RetiredGradeException;
import net.officefloor.hq.app.role.PermissionDeniedException;
import net.officefloor.hq.app.role.Role;
import net.officefloor.hq.app.role.RoleService;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Keeps the list of people on a sheet: adds them and edits their name and grade. */
@Service
public class PersonService {

    private final PersonRepository people;
    private final SheetService sheets;
    private final Audit audit;
    private final EntityManager entityManager;
    private final RollupService rollup;
    private final SheetRepository sheetRepository;
    private final SheetTagRepository sheetTags;
    private final PersonSnapshotRepository snapshots;
    private final RoleService roles;

    public PersonService(PersonRepository people, SheetService sheets, Audit audit, EntityManager entityManager,
                         RollupService rollup, SheetRepository sheetRepository, SheetTagRepository sheetTags,
                         PersonSnapshotRepository snapshots, RoleService roles) {
        this.roles = roles;
        this.snapshots = snapshots;
        this.sheetTags = sheetTags;
        this.sheetRepository = sheetRepository;
        this.people = people;
        this.sheets = sheets;
        this.audit = audit;
        this.entityManager = entityManager;
        this.rollup = rollup;
    }

    @Transactional(readOnly = true)
    public List<Person> list(String sheetId) {
        sheets.get(sheetId);
        return people.findBySheetIdOrderByPositionAscIdAsc(sheetId);
    }

    /** The sheet's snapshot lines by person id, each person's oldest first. */
    @Transactional(readOnly = true)
    public java.util.Map<Long, List<PersonSnapshot>> snapshots(String sheetId) {
        java.util.Map<Long, List<PersonSnapshot>> out = new java.util.HashMap<>();
        for (PersonSnapshot s : snapshots.findBySheetIdOrderByIdAsc(sheetId)) {
            out.computeIfAbsent(s.getPersonId(), k -> new java.util.ArrayList<>()).add(s);
        }
        return out;
    }

    @Transactional
    public Person add(String sheetId, String user, String name, String grade, Integer terms,
                      String contact) {
        return add(sheetId, user, name, grade, terms, contact, List.of());
    }

    /** Adds a person with these tags (already cleaned). */
    @Transactional
    public Person add(String sheetId, String user, String name, String grade, Integer terms,
                      String contact, List<String> tags) {
        return add(sheetId, user, name, grade, terms, null, contact, tags);
    }

    /**
     * Adds a person with these tags (already cleaned), their terms recorded from {@code termsFrom}
     * (none: from the beginning of time).
     */
    @Transactional
    public Person add(String sheetId, String user, String name, String grade, Integer terms,
                      LocalDate termsFrom, String contact, List<String> tags) {
        sheets.get(sheetId);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        String trimmed = name.strip();
        requireChoosable(sheetId, grade);
        requireUnique(sheetId, null, trimmed);
        String contactValue = normalContact(contact);
        requireUniqueContact(sheetId, null, contactValue);
        Person fresh = new Person(sheetId, trimmed, grade);
        if (termsFrom != null) {
            if (terms != null) fresh.setTermsFrom(termsFrom, terms);
        } else {
            fresh.setTerms(terms);
        }
        Integer termsToday = fresh.termsOn(sheets.today(sheetId));
        fresh.setContact(contactValue);
        fresh.setTags(tags);
        useTags(sheetId, tags);
        fresh.setPosition(people.nextPosition(sheetId));
        Person person = people.saveAndFlush(fresh);
        audit.recordOnCommit(record("PERSON_ADDED", sheetId, user, person.getName(), person.getFirstGrade())
                + (terms != null ? " terms=" + (termsToday != null ? termsToday : "") : "")
                + (contactValue != null ? " contact=" + contactValue : ""));
        rollup.recordChanges(sheetId, user, before);
        return person;
    }

    /**
     * Saves a person's name and grade. {@code version} is the version the editor loaded: when the
     * person has been saved since, the save is refused and nothing is stored. The grade is recorded
     * from {@code gradeFrom} (the sheet's today when none), keeping the grades already recorded;
     * except that a save leaving the grade as it is in force today, with no from-date, records none.
     */
    @Transactional
    public Person edit(String sheetId, String user, Long id, Long version, String name, String grade,
                       LocalDate gradeFrom, Integer terms, String contact) {
        return edit(sheetId, user, id, version, name, grade, gradeFrom, terms, contact, null);
    }

    /**
     * Gives a person a grade from the sheet's today, saved exactly as the person form would save it
     * with their name, terms, contact and tags kept. {@code version} as for {@link #edit}.
     */
    @Transactional
    public Person grade(String sheetId, String user, Long id, Long version, String grade) {
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, id));
        return editKeepingTerms(sheetId, user, id, version, person.getName(), grade, null, person.getContact());
    }

    /**
     * As {@link #edit}, keeping the person's terms exactly as they are held (dated ones included), so
     * the save records no change of terms.
     */
    @Transactional
    public Person editKeepingTerms(String sheetId, String user, Long id, Long version, String name, String grade,
                                   LocalDate gradeFrom, String contact) {
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, id));
        java.util.TreeMap<LocalDate, Integer> dated = person.getTermsFrom();
        if (dated.isEmpty()) {
            return edit(sheetId, user, id, version, name, grade, gradeFrom, person.getTerms(), null, contact, null);
        }
        // Re-recording the latest dated terms as they are changes nothing.
        java.util.Map.Entry<LocalDate, Integer> last = dated.lastEntry();
        return edit(sheetId, user, id, version, name, grade, gradeFrom, last.getValue(), last.getKey(), contact, null);
    }

    /** As {@link #edit}, also setting the person's tags (already cleaned); null keeps those held. */
    @Transactional
    public Person edit(String sheetId, String user, Long id, Long version, String name, String grade,
                       LocalDate gradeFrom, Integer terms, String contact, List<String> tags) {
        return edit(sheetId, user, id, version, name, grade, gradeFrom, terms, null, contact, tags);
    }

    /**
     * As {@link #edit}, the terms recorded from {@code termsFrom}, keeping those already recorded (a
     * save for a from-date already recorded replaces it); with no from-date they are recorded (or
     * cleared, when none) from the beginning of time.
     */
    @Transactional
    public Person edit(String sheetId, String user, Long id, Long version, String name, String grade,
                       LocalDate gradeFrom, Integer terms, LocalDate termsFrom, String contact, List<String> tags) {
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, id));
        if (version != null && version != person.getVersion()) {
            throw new StalePersonException(sheetId, id);
        }
        // Every save makes a new version, even one that changes nothing, and a save racing this
        // one from the same loaded version fails here rather than overwriting it.
        entityManager.lock(person, LockModeType.PESSIMISTIC_FORCE_INCREMENT);
        String trimmed = name.strip();
        requireUnique(sheetId, id, trimmed);
        // A person clashing with the sheet's tree may only be saved under a name that no longer
        // clashes, with none of their aliases clashing either.
        java.util.Set<String> treeNames = treeNames(sheetId);
        if (treeNames.contains(key(trimmed))) {
            throw new DuplicatePersonNameException(sheetId, trimmed);
        }
        for (String alias : person.getAliases()) {
            if (treeNames.contains(key(alias))) {
                throw new DuplicatePersonNameException(sheetId, alias);
            }
        }
        String contactValue = normalContact(contact);
        requireUniqueContact(sheetId, id, contactValue);
        LocalDate today = sheets.today(sheetId);
        // Leaving the grade as it is in force today, with no from-date, is not a choice of it: a
        // person on a retired grade keeps it.
        boolean gradeChosen = gradeFrom != null || !grade.equals(person.gradeOn(today));
        if (gradeChosen) {
            requireChoosable(sheetId, grade);
        }
        person.setName(trimmed);
        if (gradeChosen) {
            person.setGradeFrom(gradeFrom != null ? gradeFrom : today, grade);
        }
        // The person's own terms: recorded (and audited, as those in force on the sheet's today)
        // only when they differ from those held.
        boolean termsChanged;
        if (termsFrom != null) {
            java.util.TreeMap<LocalDate, Integer> held = person.getTermsFrom();
            termsChanged = !held.containsKey(termsFrom) || !java.util.Objects.equals(terms, held.get(termsFrom));
            person.setTermsFrom(termsFrom, terms);
        } else {
            // (also when they differ from those in force on the sheet's today, which a later dated
            // record may hold)
            termsChanged = !java.util.Objects.equals(terms, person.getTerms())
                    || !java.util.Objects.equals(terms, person.termsOn(today));
            person.setTerms(terms);
        }
        Integer termsToday = person.termsOn(today);
        // The person's contact: audited only when it differs from the one held (empty when cleared).
        boolean contactChanged = !java.util.Objects.equals(contactValue, person.getContact());
        person.setContact(contactValue);
        if (tags != null) {
            person.setTags(tags);
            useTags(sheetId, tags);
        }
        people.flush();
        audit.recordOnCommit(record("PERSON_EDITED", sheetId, user, person.getName(), person.gradeOn(today))
                + (termsChanged ? " terms=" + (termsToday != null ? termsToday : "") : "")
                + (contactChanged ? " contact=" + (contactValue != null ? contactValue : "") : ""));
        rollup.recordChanges(sheetId, user, before);
        return person;
    }

    /**
     * Retires a person from a date (the sheet's today when none is given). From then on they count
     * as retired, whatever the date; no claim dated after it can be added to them. Once the sheet's
     * today reaches it, their OPEN and PENDING claims not bound by a statement count in no live total.
     */
    @Transactional
    public Person retire(String sheetId, String user, Long id, LocalDate from) {
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, id));
        LocalDate on = from != null ? from : sheets.today(sheetId);
        person.setRetiredFrom(on);
        people.flush();
        audit.recordOnCommit("PERSON_RETIRED sheet=" + sheetId + " by=" + user.strip()
                + " name=" + person.getName() + " from=" + on);
        rollup.recordChanges(sheetId, user, before);
        return person;
    }

    /**
     * Unretires a retired person on the sheet's today: they are no longer retired, and the retirement
     * is kept as a past one from its from-date to today. Anyone not retired is refused (409).
     */
    @Transactional
    public Person unretire(String sheetId, String user, Long id) {
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, id));
        if (!person.isRetired()) {
            throw new NotRetiredException(person.getName() + " is not retired");
        }
        LocalDate on = sheets.today(sheetId);
        person.unretire(on);
        people.flush();
        audit.recordOnCommit("PERSON_UNRETIRED sheet=" + sheetId + " by=" + user.strip()
                + " name=" + person.getName() + " on=" + on);
        rollup.recordChanges(sheetId, user, before);
        return person;
    }

    /**
     * Adds a hold to a person, from {@code from} (the sheet's today when none) to {@code to} (none:
     * open-ended). Their OPEN claims dated within it, unless bound by a statement, count in no live
     * total. A to-date before the from-date is refused.
     */
    @Transactional
    public Person hold(String sheetId, String user, Long id, LocalDate from, LocalDate to) {
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, id));
        LocalDate start = from != null ? from : sheets.today(sheetId);
        if (to != null && to.isBefore(start)) {
            throw new BadHoldException("A hold may not end (" + to + ") before it starts (" + start + ")");
        }
        person.addHold(start, to);
        people.flush();
        audit.recordOnCommit("PERSON_HELD sheet=" + sheetId + " by=" + user.strip()
                + " name=" + person.getName() + " from=" + start);
        rollup.recordChanges(sheetId, user, before);
        return person;
    }

    /**
     * A steward flags a person with a reason until a date (none: the sheet's today), replacing any
     * flag they had. While the sheet's today is on or before that date only a steward may open a claim
     * of theirs. Refused (403) to anyone but a steward, and (400) for a blank reason.
     */
    @Transactional
    public Person flag(String sheetId, String user, Long id, String reason, LocalDate until) {
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, id));
        String by = user.strip();
        if (roles.roleOf(sheetId, by) != Role.STEWARD) {
            throw new PermissionDeniedException(by + " is not a steward: only a steward may flag a person");
        }
        String why = reason == null ? "" : reason.strip();
        if (why.isEmpty()) {
            throw new BadFlagException("A flag needs a reason");
        }
        LocalDate last = until != null ? until : sheets.today(sheetId);
        person.flag(why, last);
        people.flush();
        audit.recordOnCommit("PERSON_FLAGGED sheet=" + sheetId + " by=" + by
                + " name=" + person.getName() + " reason=" + why + " until=" + last);
        return person;
    }

    /**
     * Sets a person's approver: a user who may approve or reject their PENDING claims as a steward may
     * (but not one they opened or last edited). A blank name clears it (APPROVER_SET).
     */
    @Transactional
    public Person setApprover(String sheetId, String user, Long id, String approver) {
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, id));
        String by = user.strip();
        String name = approver == null ? "" : approver.strip();
        person.setApprover(name.isEmpty() ? null : name);
        people.flush();
        audit.recordOnCommit("APPROVER_SET sheet=" + sheetId + " by=" + by
                + " name=" + person.getName() + " user=" + name);
        return person;
    }

    /**
     * Moves a person one place up or down the list, swapping them with the person above or below. The
     * top person may not move up, nor the bottom one down: refused (409), changing nothing.
     */
    @Transactional
    public Person move(String sheetId, String user, Long id, boolean up) {
        sheets.get(sheetId);
        List<Person> listed = people.findBySheetIdOrderByPositionAscIdAsc(sheetId);
        int at = -1;
        for (int i = 0; i < listed.size(); i++) {
            if (listed.get(i).getId().equals(id)) at = i;
        }
        if (at < 0) {
            throw new PersonNotFoundException(sheetId, id);
        }
        int to = up ? at - 1 : at + 1;
        if (to < 0 || to >= listed.size()) {
            throw new PersonMoveException(listed.get(at).getName() + " is already at the "
                    + (up ? "top" : "bottom") + " of the list");
        }
        Person person = listed.get(at);
        Person other = listed.get(to);
        if (person.getPosition() != other.getPosition()) {
            long was = person.getPosition();
            person.setPosition(other.getPosition());
            other.setPosition(was);
        } else {
            // Two people sharing a position (added at once): number the list afresh, with the swap.
            for (int i = 0; i < listed.size(); i++) {
                int place = i == at ? to : i == to ? at : i;
                listed.get(i).setPosition(place + 1);
            }
        }
        people.flush();
        audit.recordOnCommit("PERSON_MOVED sheet=" + sheetId + " by=" + user.strip()
                + " name=" + person.getName() + " position=" + (to + 1));
        return person;
    }

    /**
     * Adds an alias to a person. A blank alias is refused (400); one equal, ignoring case and
     * surrounding spaces, to any name or alias on the sheet is refused (409).
     */
    @Transactional
    public Person addAlias(String sheetId, String user, Long id, String alias) {
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, id));
        String trimmed = alias == null ? "" : alias.strip();
        if (trimmed.isEmpty()) {
            throw new BadAliasException("An alias may not be blank");
        }
        requireUnique(sheetId, null, trimmed);
        person.addAlias(trimmed);
        people.flush();
        audit.recordOnCommit("PERSON_ALIAS_ADDED sheet=" + sheetId + " by=" + user.strip()
                + " name=" + person.getName() + " alias=" + trimmed);
        return person;
    }

    private static String record(String event, String sheetId, String user, String name, String grade) {
        return event + " sheet=" + sheetId + " by=" + user.strip()
                + " name=" + name + " grade=" + grade;
    }

    /** Refuses (409) a retired grade being chosen for a person. */
    private void requireChoosable(String sheetId, String grade) {
        if (!sheets.get(sheetId).hasGrade(grade)) {
            throw new net.officefloor.hq.app.grade.UnknownGradeException("No grade " + grade);
        }
        if (sheets.get(sheetId).isGradeRetired(grade)) {
            throw new RetiredGradeException("Grade " + grade + " is retired");
        }
    }

    /** Keeps every tag in {@code tags} among those ever used on the sheet. */
    private void useTags(String sheetId, List<String> tags) {
        for (String t : tags) {
            if (!sheetTags.existsBySheetIdAndTag(sheetId, t)) {
                sheetTags.save(new SheetTag(sheetId, t));
            }
        }
    }

    /** A contact as stored: trimmed and lower-cased; a blank one (or none) is null. */
    static String normalContact(String contact) {
        if (contact == null) return null;
        String c = contact.strip().toLowerCase(java.util.Locale.ROOT);
        return c.isEmpty() ? null : c;
    }

    /** Refuses a contact another person on the sheet (other than {@code self}) already has. */
    private void requireUniqueContact(String sheetId, Long self, String contact) {
        if (contact == null) return;
        boolean taken = people.findBySheetIdAndContact(sheetId, contact).stream()
                .anyMatch(p -> !p.getId().equals(self));
        if (taken) {
            throw new DuplicateContactException(sheetId, contact);
        }
    }

    /**
     * Refuses a name another person on the sheet (other than {@code self}) already has, or that is
     * any alias on the sheet (the person's own included).
     */
    private void requireUnique(String sheetId, Long self, String name) {
        boolean taken = people.findBySheetIdAndNameIgnoreCase(sheetId, name).stream()
                .anyMatch(p -> !p.getId().equals(self))
                || !people.findBySheetIdAndAlias(sheetId, name).isEmpty()
                || treeSheetIds(sheetId).stream().anyMatch(other ->
                        !people.findBySheetIdAndNameOrAlias(other, name).isEmpty());
        if (taken) {
            throw new DuplicatePersonNameException(sheetId, name);
        }
    }

    /**
     * The other sheets of the sheet's tree, among those that exist: its ancestors (its parent, the
     * parent's parent, ...), and its descendants (its children, their children, ...).
     */
    public java.util.Set<String> treeSheetIds(String sheetId) {
        java.util.Set<String> out = new java.util.LinkedHashSet<>();
        String at = sheetRepository.findById(sheetId).map(Sheet::getParentId).orElse(null);
        while (at != null && !at.equals(sheetId) && !out.contains(at)) {
            java.util.Optional<Sheet> parent = sheetRepository.findById(at);
            if (parent.isEmpty()) break;
            out.add(at);
            at = parent.get().getParentId();
        }
        java.util.Deque<String> todo = new java.util.ArrayDeque<>(sheetRepository.childIdsOf(sheetId));
        java.util.Set<String> seen = new java.util.HashSet<>();
        seen.add(sheetId);
        while (!todo.isEmpty()) {
            String child = todo.pop();
            if (!seen.add(child)) continue;
            out.add(child);
            todo.addAll(sheetRepository.childIdsOf(child));
        }
        out.remove(sheetId);
        return out;
    }

    /** Every name and alias used on the other sheets of the sheet's tree, as compared (lower-cased). */
    public java.util.Set<String> treeNames(String sheetId) {
        java.util.Set<String> names = new java.util.HashSet<>();
        for (String other : treeSheetIds(sheetId)) {
            for (Person p : people.findBySheetIdOrderByPositionAscIdAsc(other)) {
                names.add(key(p.getName()));
                p.getAliases().forEach(a -> names.add(key(a)));
            }
        }
        return names;
    }

    /** Whether the person's name or any alias is in use on another sheet of their sheet's tree. */
    public static boolean clashes(Person p, java.util.Set<String> treeNames) {
        return treeNames.contains(key(p.getName()))
                || p.getAliases().stream().anyMatch(a -> treeNames.contains(key(a)));
    }

    private static String key(String name) {
        return name.strip().toLowerCase(java.util.Locale.ROOT);
    }
}
