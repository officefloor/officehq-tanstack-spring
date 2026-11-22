package net.officefloor.hq.app.person;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.claim.SheetTag;
import net.officefloor.hq.app.claim.SheetTagRepository;
import net.officefloor.hq.app.sheet.SheetNotFoundException;
import net.officefloor.hq.app.sheet.SheetRepository;
import net.officefloor.hq.app.sheet.SheetService;
import net.officefloor.hq.app.grade.GradeRetiredException;
import net.officefloor.hq.app.grade.RetiredGradeRepository;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PersonService {

    private final PersonRepository people;
    private final PersonAliasRepository aliases;
    private final SheetRepository sheets;
    private final SheetService sheetService;
    private final Audit audit;
    private final SheetTagRepository tagsUsed;
    private final RetiredGradeRepository retiredGrades;

    private final net.officefloor.hq.app.grade.GradeCatalog gradeCatalog;

    public PersonService(PersonRepository people, PersonAliasRepository aliases, SheetRepository sheets,
            SheetService sheetService, Audit audit, SheetTagRepository tagsUsed,
            RetiredGradeRepository retiredGrades, net.officefloor.hq.app.grade.GradeCatalog gradeCatalog) {
        this.retiredGrades = retiredGrades;
        this.gradeCatalog = gradeCatalog;
        this.tagsUsed = tagsUsed;
        this.people = people;
        this.aliases = aliases;
        this.sheets = sheets;
        this.sheetService = sheetService;
        this.audit = audit;
    }


    /** Makes every grade record on {@code from} of each of the people {@code into} instead (a grade merge). */
    @Transactional
    public void replaceGrade(String sheet, java.util.Collection<Long> ids, Grade from, Grade into) {
        for (Long id : ids) {
            people.findByIdAndSheetId(id, sheet).ifPresent(p -> p.replaceGrade(from, into));
        }
        people.flush();
    }

    /** Refuses a grade retired on the sheet: it may not be chosen for a person. */
    @Transactional(readOnly = true)
    public void requireGradeOpen(String sheet, Grade grade) {
        gradeCatalog.require(sheet, grade);
        if (retiredGrades.existsBySheetIdAndGrade(sheet, grade)) {
            throw new GradeRetiredException(sheet, grade);
        }
    }

    /**
     * Whether an edit giving the person {@code grade} from {@code gradeFrom} (null: none) chooses the
     * grade: it does unless it leaves the grade as the row shows it, with no from-date.
     */
    public static boolean choosesGrade(Person person, Grade grade, LocalDate gradeFrom, LocalDate today) {
        return gradeFrom != null || grade != person.gradeOn(today);
    }

    /** The position a person added to the sheet now takes: after everyone listed. */
    @Transactional(readOnly = true)
    public int nextPosition(String sheet) {
        Integer max = people.maxPosition(sheet);
        return max == null ? 1 : max + 1;
    }

    /**
     * Swaps the person with the one above ({@code up}) or below them in the list. Refused when the
     * person is already at the top (moving up) or the bottom (moving down).
     */
    @Transactional
    public Person move(String sheet, String user, Long id, boolean up) {
        requireSheet(sheet);
        List<Person> list = people.findBySheetIdOrderByPositionAscIdAsc(sheet);
        int at = -1;
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).getId().equals(id)) {
                at = i;
            }
        }
        if (at < 0) {
            throw new PersonNotFoundException(sheet, id);
        }
        int to = up ? at - 1 : at + 1;
        if (to < 0 || to >= list.size()) {
            throw new PersonMoveRefusedException(list.get(at).getName() + " is already at the "
                    + (up ? "top" : "bottom") + " of the list");
        }
        // number everyone by their place in the list, with the two swapped
        Person person = list.get(at);
        list.set(at, list.get(to));
        list.set(to, person);
        for (int i = 0; i < list.size(); i++) {
            list.get(i).setPosition(i + 1);
        }
        people.saveAllAndFlush(list);
        audit.recordOnCommit("PERSON_MOVED sheet=" + sheet + " by=" + user.strip() + " name=" + person.getName()
                + " position=" + (to + 1));
        return person;
    }

    /** The sheet's people, in list order. */
    @Transactional(readOnly = true)
    public List<Person> list(String sheet) {
        requireSheet(sheet);
        return people.findBySheetIdOrderByPositionAscIdAsc(sheet);
    }

    /** The person on the sheet with this id. */
    @Transactional(readOnly = true)
    public Person get(String sheet, Long id) {
        return people.findByIdAndSheetId(id, sheet).orElseThrow(() -> new PersonNotFoundException(sheet, id));
    }

    /** The person on the sheet with this name or alias (as names are compared), if any. */
    @Transactional(readOnly = true)
    public Optional<Person> findByNameOrAlias(String sheet, String name) {
        String key = Person.keyOf(name);
        return people.findBySheetIdAndNameKey(sheet, key)
                .or(() -> aliases.findFirstBySheetIdAndAliasKeyOrderByIdAsc(sheet, key)
                        .flatMap(a -> people.findByIdAndSheetId(a.getPersonId(), sheet)));
    }

    /** Each person's aliases (by person id), sorted as names are compared; a person with none is left out. */
    @Transactional(readOnly = true)
    public Map<Long, List<String>> aliases(String sheet) {
        Map<Long, List<String>> by = new HashMap<>();
        for (PersonAlias a : aliases.findBySheetIdOrderByAliasKeyAscIdAsc(sheet)) {
            by.computeIfAbsent(a.getPersonId(), k -> new ArrayList<>()).add(a.getAlias());
        }
        return by;
    }

    /**
     * Gives a person an alias, refused when blank or when it equals, as names are compared, any
     * name or alias on the sheet (the person's own included).
     */
    @Transactional
    public Person addAlias(String sheet, String user, Long id, String alias) {
        Person person = people.findByIdAndSheetId(id, sheet)
                .orElseThrow(() -> new PersonNotFoundException(sheet, id));
        if (alias == null || alias.isBlank()) {
            throw new PersonAliasRefusedException("An alias may not be blank");
        }
        String key = Person.keyOf(alias);
        if (people.findBySheetIdAndNameKey(sheet, key).isPresent() || aliases.existsBySheetIdAndAliasKey(sheet, key)
                || usedInTree(sheet, key)) {
            throw new PersonAliasRefusedException("The name " + alias.strip() + " is already in use on sheet " + sheet);
        }
        PersonAlias saved = aliases.saveAndFlush(new PersonAlias(sheet, person.getId(), alias));
        audit.recordOnCommit("PERSON_ALIAS_ADDED sheet=" + sheet + " by=" + user.strip() + " name=" + person.getName()
                + " alias=" + saved.getAlias());
        return person;
    }

    /** Adds a person to the sheet. */
    @Transactional
    public Person add(String sheet, String user, String name, Grade grade) {
        return add(sheet, user, name, grade, null);
    }

    /** Adds a person to the sheet with their own terms in days (null: none). */
    @Transactional
    public Person add(String sheet, String user, String name, Grade grade, Integer terms) {
        return add(sheet, user, name, grade, terms, null);
    }

    /** Adds a person with their own terms (null: none) and contact (blank or null: none). */
    @Transactional
    public Person add(String sheet, String user, String name, Grade grade, Integer terms, String contact) {
        return add(sheet, user, name, grade, terms, contact, null);
    }

    /** Adds a person with their own terms, contact and tags (comma separated; blank or null: none). */
    @Transactional
    public Person add(String sheet, String user, String name, Grade grade, Integer terms, String contact,
            String tags) {
        return add(sheet, user, name, grade, terms, null, contact, tags);
    }

    /**
     * Adds a person with their own terms recorded from {@code termsFrom} (null: from the beginning of
     * time), contact and tags.
     */
    @Transactional
    public Person add(String sheet, String user, String name, Grade grade, Integer terms, LocalDate termsFrom,
            String contact, String tags) {
        requireSheet(sheet);
        requireGradeOpen(sheet, grade);
        requireNameFree(sheet, name, null);
        String key = Person.contactOf(contact);
        requireContactFree(sheet, key, null);
        Person created = new Person(sheet, name, grade);
        if (termsFrom == null) {
            created.setTerms(terms);
        } else {
            created.setTermsFrom(terms, termsFrom);
        }
        created.setContact(key);
        created.setTags(tags);
        created.setAddedOn(sheetService.today(sheet));
        created.setPosition(nextPosition(sheet));
        Person person = people.saveAndFlush(created);
        noteTags(sheet, person);
        Integer termsNow = person.termsOn(sheetService.today(sheet));
        record("PERSON_ADDED", sheet, user, person, sheetService.today(sheet),
                (termsNow != null ? " terms=" + termsNow : "") + (key != null ? " contact=" + key : ""));
        return person;
    }

    /**
     * Refuses a new person the person form would refuse on this sheet: a name already a name or
     * alias on the sheet or its tree, or a contact another person has.
     */
    @Transactional(readOnly = true)
    public void requireAddable(String sheet, String name, String contact) {
        requireSheet(sheet);
        requireNameFree(sheet, name, null);
        requireContactFree(sheet, Person.contactOf(contact), null);
    }

    /**
     * Refuses an edit of the person keeping their name the person form would refuse: aliases that
     * clash across the sheet's tree, or a contact (null: kept) another person has.
     */
    @Transactional(readOnly = true)
    public void requireEditable(String sheet, Long id, String contact) {
        Person person = people.findByIdAndSheetId(id, sheet)
                .orElseThrow(() -> new PersonNotFoundException(sheet, id));
        requireNameFree(sheet, person.getName(), id);
        for (PersonAlias a : aliases.findBySheetIdAndPersonIdOrderByIdAsc(sheet, id)) {
            if (usedInTree(sheet, a.getAliasKey())) {
                throw new PersonNameTakenException(sheet, a.getAlias());
            }
        }
        requireContactFree(sheet, Person.contactOf(contact), id);
    }

    /**
     * Changes a person's name and grade, refused when the person is no longer at {@code version}
     * (someone else saved it since the editor loaded it). {@code terms} are the person's own terms
     * as the form gave them (null: none).
     */
    @Transactional
    public Person update(String sheet, String user, Long id, long version, String name, Grade grade,
            LocalDate gradeFrom, Integer terms) {
        return update(sheet, user, id, version, name, grade, gradeFrom, terms, null, false);
    }

    /**
     * As {@link #update(String, String, Long, long, String, Grade, LocalDate, Integer)}, also setting
     * the contact (blank: none) when {@code withContact}; a contact another person has is refused.
     */
    @Transactional
    public Person update(String sheet, String user, Long id, long version, String name, Grade grade,
            LocalDate gradeFrom, Integer terms, String contact, boolean withContact) {
        return update(sheet, user, id, version, name, grade, gradeFrom, terms, contact, withContact, null);
    }

    /** As above, also setting the person's tags (comma separated; blank: none; null: kept). */
    @Transactional
    public Person update(String sheet, String user, Long id, long version, String name, Grade grade,
            LocalDate gradeFrom, Integer terms, String contact, boolean withContact, String tags) {
        return update(sheet, user, id, version, name, grade, gradeFrom, terms, null, contact, withContact, tags);
    }

    /**
     * As above, recording the terms from {@code termsFrom}, keeping those already recorded (replacing
     * those from the same date); a null from-date records them from the beginning of time, unless they
     * are the terms in force on the sheet's today, which records nothing.
     */
    @Transactional
    public Person update(String sheet, String user, Long id, long version, String name, Grade grade,
            LocalDate gradeFrom, Integer terms, LocalDate termsFrom, String contact, boolean withContact,
            String tags) {
        Person person = people.findByIdAndSheetId(id, sheet)
                .orElseThrow(() -> new PersonNotFoundException(sheet, id));
        if (person.getVersion() != version) {
            throw new PersonStaleException(sheet, id);
        }
        if (choosesGrade(person, grade, gradeFrom, sheetService.today(sheet))) {
            requireGradeOpen(sheet, grade);
        }
        requireNameFree(sheet, name, id);
        // a person whose aliases clash across the sheet's tree may not be edited until they no longer do
        for (PersonAlias a : aliases.findBySheetIdAndPersonIdOrderByIdAsc(sheet, id)) {
            if (usedInTree(sheet, a.getAliasKey())) {
                throw new PersonNameTakenException(sheet, a.getAlias());
            }
        }
        String key = withContact ? Person.contactOf(contact) : person.getContact();
        requireContactFree(sheet, key, id);
        boolean contactChanged = !java.util.Objects.equals(person.getContact(), key);
        person.setName(name);
        person.setContact(key);
        if (tags != null) {
            person.setTags(tags);
        }
        LocalDate today = sheetService.today(sheet);
        // terms with a from-date are recorded from it; without one, terms changed from what the row
        // showed are recorded from the beginning of time; left as they were (or cleared when there
        // were none), they add nothing
        java.util.List<PersonTerms> beforeDated = java.util.List.copyOf(person.getTermsFrom());
        boolean termsChanged;
        if (termsFrom != null) {
            java.util.Optional<PersonTerms> same = beforeDated.stream()
                    .filter(t -> t.getFrom().equals(termsFrom)).findFirst();
            termsChanged = same.isEmpty() || !java.util.Objects.equals(same.get().getTerms(), terms);
            if (termsChanged) {
                person.setTermsFrom(terms, termsFrom);
            }
        } else if (!java.util.Objects.equals(person.termsOn(today), terms)) {
            // changed from what the row showed: recorded, even when the base terms already were these
            termsChanged = true;
            person.setTerms(terms);
        } else {
            termsChanged = false;
        }
        // a blank from-date leaving the grade as the row showed it records nothing
        if (choosesGrade(person, grade, gradeFrom, today)) {
            person.setGradeFrom(grade, gradeFrom != null ? gradeFrom : today);
        }
        try {
            people.flush();
        } catch (ObjectOptimisticLockingFailureException e) {
            // saved by someone else between the read above and this write
            throw new PersonStaleException(sheet, id);
        }
        noteTags(sheet, person);
        record("PERSON_EDITED", sheet, user, person, today,
                (termsChanged ? " terms=" + (person.termsOn(today) != null ? person.termsOn(today) : "") : "")
                        + (contactChanged ? " contact=" + (key != null ? key : "") : ""));
        return person;
    }

    /** Retires a person from a date; a missing date takes the sheet's today. */
    @Transactional
    public Person retire(String sheet, String user, Long id, LocalDate from) {
        Person person = people.findByIdAndSheetId(id, sheet)
                .orElseThrow(() -> new PersonNotFoundException(sheet, id));
        LocalDate on = from != null ? from : sheetService.today(sheet);
        person.retire(on, sheetService.today(sheet));
        people.flush();
        audit.recordOnCommit("PERSON_RETIRED sheet=" + sheet + " by=" + user.strip() + " name=" + person.getName()
                + " from=" + on);
        return person;
    }

    /** Unretires a retired person on the sheet's today; refused for anyone not retired. */
    @Transactional
    public Person unretire(String sheet, String user, Long id) {
        Person person = people.findByIdAndSheetId(id, sheet)
                .orElseThrow(() -> new PersonNotFoundException(sheet, id));
        LocalDate today = sheetService.today(sheet);
        person.unretire(today);
        people.flush();
        audit.recordOnCommit("PERSON_UNRETIRED sheet=" + sheet + " by=" + user.strip() + " name=" + person.getName()
                + " on=" + today);
        return person;
    }

    /**
     * Flags a person with a reason until a date (missing: the sheet's today), writing PERSON_FLAGGED.
     * Refused for anyone but a steward, or a blank reason.
     */
    @Transactional
    public Person flag(String sheet, String user, Long id, String reason, LocalDate until, boolean steward) {
        Person person = people.findByIdAndSheetId(id, sheet)
                .orElseThrow(() -> new PersonNotFoundException(sheet, id));
        if (!steward) {
            throw new FlagRefusedException("Only a steward may flag a person");
        }
        if (reason == null || reason.isBlank()) {
            throw new FlagRefusedException("A flag needs a reason");
        }
        String why = reason.strip();
        LocalDate to = until != null ? until : sheetService.today(sheet);
        person.flag(why, to);
        people.flush();
        audit.recordOnCommit("PERSON_FLAGGED sheet=" + sheet + " by=" + user.strip() + " name=" + person.getName()
                + " reason=" + why + " until=" + to);
        return person;
    }

    /**
     * Sets the person's approver (blank: none), the user who may approve or reject their PENDING claims
     * as a steward may, writing APPROVER_SET.
     */
    @Transactional
    public Person setApprover(String sheet, String user, Long id, String approver) {
        Person person = people.findByIdAndSheetId(id, sheet)
                .orElseThrow(() -> new PersonNotFoundException(sheet, id));
        String who = approver == null || approver.isBlank() ? null : approver.strip();
        person.setApprover(who);
        people.flush();
        audit.recordOnCommit("APPROVER_SET sheet=" + sheet + " by=" + user.strip() + " name=" + person.getName()
                + " user=" + (who == null ? "" : who));
        return person;
    }

    /**
     * Puts a person on hold from a date (missing: the sheet's today) to an optional to-date, refused
     * when the to-date is before the from-date.
     */
    @Transactional
    public Person hold(String sheet, String user, Long id, LocalDate from, LocalDate to) {
        Person person = people.findByIdAndSheetId(id, sheet)
                .orElseThrow(() -> new PersonNotFoundException(sheet, id));
        LocalDate on = from != null ? from : sheetService.today(sheet);
        if (to != null && to.isBefore(on)) {
            throw new HoldRefusedException(person.getName(), on, to);
        }
        person.hold(new PersonHold(on, to, sheetService.today(sheet)));
        people.flush();
        audit.recordOnCommit("PERSON_HELD sheet=" + sheet + " by=" + user.strip() + " name=" + person.getName()
                + " from=" + on);
        return person;
    }

    private void record(String event, String sheet, String user, Person person, LocalDate today, String extra) {
        audit.recordOnCommit(event + " sheet=" + sheet + " by=" + user.strip()
                + " name=" + person.getName() + " grade=" + person.gradeOn(today) + extra);
    }

    /** Refuses a name another person on the sheet (other than {@code self}) already has. */
    private void requireNameFree(String sheet, String name, Long self) {
        people.findBySheetIdAndNameKey(sheet, Person.keyOf(name))
                .filter(other -> !other.getId().equals(self))
                .ifPresent(other -> {
                    throw new PersonNameTakenException(sheet, name.strip());
                });
        if (aliases.existsBySheetIdAndAliasKey(sheet, Person.keyOf(name)) || usedInTree(sheet, Person.keyOf(name))) {
            throw new PersonNameTakenException(sheet, name.strip());
        }
    }

    /**
     * The other sheets of the sheet's tree that exist: its ancestors, and its descendants and theirs.
     */
    @Transactional(readOnly = true)
    public Set<String> tree(String sheet) {
        Set<String> tree = new LinkedHashSet<>();
        Set<String> seen = new HashSet<>();
        seen.add(sheet);
        for (String up = sheetService.parent(sheet); up != null && seen.add(up); up = sheetService.parent(up)) {
            if (sheets.existsById(up)) {
                tree.add(up);
            }
        }
        Set<String> down = new HashSet<>();
        down.add(sheet);
        Deque<String> queue = new ArrayDeque<>(List.of(sheet));
        while (!queue.isEmpty()) {
            for (String child : sheetService.children(queue.poll())) {
                if (down.add(child)) {
                    tree.add(child);
                    queue.add(child);
                }
            }
        }
        tree.remove(sheet);
        return tree;
    }

    /** Whether any other sheet of the sheet's tree has this name key as a name or alias. */
    private boolean usedInTree(String sheet, String key) {
        for (String other : tree(sheet)) {
            if (people.findBySheetIdAndNameKey(other, key).isPresent()
                    || aliases.existsBySheetIdAndAliasKey(other, key)) {
                return true;
            }
        }
        return false;
    }

    /** The ids of the sheet's people whose name or an alias is a name or alias on another sheet of its tree. */
    @Transactional(readOnly = true)
    public Set<Long> clashing(String sheet) {
        Set<String> used = new HashSet<>();
        for (String other : tree(sheet)) {
            people.findBySheetIdOrderByPositionAscIdAsc(other).forEach(p -> used.add(Person.keyOf(p.getName())));
            aliases.findBySheetIdOrderByAliasKeyAscIdAsc(other).forEach(a -> used.add(a.getAliasKey()));
        }
        Set<Long> clashing = new HashSet<>();
        if (used.isEmpty()) {
            return clashing;
        }
        people.findBySheetIdOrderByPositionAscIdAsc(sheet).forEach(p -> {
            if (used.contains(Person.keyOf(p.getName()))) {
                clashing.add(p.getId());
            }
        });
        aliases.findBySheetIdOrderByAliasKeyAscIdAsc(sheet).forEach(a -> {
            if (used.contains(a.getAliasKey())) {
                clashing.add(a.getPersonId());
            }
        });
        return clashing;
    }

    /** Keeps the person's tags among the tags ever used on the sheet. */
    private void noteTags(String sheet, Person person) {
        for (String tag : person.getTags()) {
            if (!tagsUsed.existsBySheetIdAndTag(sheet, tag)) {
                tagsUsed.saveAndFlush(new SheetTag(sheet, tag));
            }
        }
    }

    /** Refuses a contact another person on the sheet (other than {@code self}) already has. */
    private void requireContactFree(String sheet, String contact, Long self) {
        if (contact == null) {
            return;
        }
        people.findBySheetIdAndContact(sheet, contact)
                .filter(other -> !other.getId().equals(self))
                .ifPresent(other -> {
                    throw new PersonContactTakenException(sheet, contact);
                });
    }

    private void requireSheet(String sheet) {
        if (!sheets.existsById(sheet)) {
            throw new SheetNotFoundException(sheet);
        }
    }
}
