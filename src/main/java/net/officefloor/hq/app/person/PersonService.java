package net.officefloor.hq.app.person;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.settings.SettingsService;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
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
    private final SettingsService settings;

    public PersonService(PersonRepository people, SheetService sheets, Audit audit, RollupService rollup,
            SettingsService settings) {
        this.settings = settings;
        this.rollup = rollup;
        this.people = people;
        this.sheets = sheets;
        this.audit = audit;
    }

    /** The sheet's people, in list order. */
    @Transactional
    public List<Person> list(String sheetId, String user) {
        sheets.load(sheetId, user);
        return people.findBySheetIdOrderByListPositionAscIdAsc(sheetId);
    }

    @Transactional
    public Person add(String sheetId, String user, String name, String grade, Integer terms, String contact) {
        return add(sheetId, user, name, grade, terms, contact, null);
    }

    /** Add a person, as {@link #add(String, String, String, String, Integer, String)}, with their tags (comma separated; blank: none). */
    @Transactional
    public Person add(String sheetId, String user, String name, String grade, Integer terms, String contact,
            String tags) {
        return add(sheetId, user, name, grade, terms, null, contact, tags);
    }

    /** Add a person, as {@link #add(String, String, String, String, Integer, String, String)}, with their
     *  terms recorded from a date (null: from the beginning of time). */
    @Transactional
    public Person add(String sheetId, String user, String name, String grade, Integer terms, LocalDate termsFrom,
            String contact, String tags) {
        if (!sheets.load(sheetId, user).hasGrade(grade)) {
            throw noSuchGrade(grade);
        }
        if (sheets.load(sheetId, user).isGradeRetired(grade)) {
            throw gradeRetired(grade);
        }
        if (people.existsBySheetIdAndNameKey(sheetId, Person.keyOf(name))
                || people.existsAlias(sheetId, Person.keyOf(name))
                || treeKeys(sheetId).contains(Person.keyOf(name))) {
            throw nameInUse();
        }
        String contactKey = Person.contactOf(contact);
        if (contactKey != null && people.existsBySheetIdAndContact(sheetId, contactKey)) {
            throw contactInUse();
        }
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Person person = new Person(sheetId, name, grade, people.nextListPosition(sheetId));
        person.setTermsFrom(termsFrom, terms);
        person.setContact(contactKey);
        person.setTags(tags);
        Person added = save(person);
        LocalDate today = sheets.today(sheetId, user);
        List<String> fields = new ArrayList<>(List.of("name=" + added.getName(),
                "grade=" + added.gradeOn(today)));
        if (added.termsOn(today) != null) {
            fields.add("terms=" + added.termsOn(today));
        }
        if (added.getContact() != null) {
            fields.add("contact=" + added.getContact());
        }
        audit.change("PERSON_ADDED", sheetId, user, fields.toArray(String[]::new));
        rollup.audit(sheetId, user, before);
        return added;
    }

    /**
     * A pasted person: the line's values, as the person form would submit them; {@code existing} is
     * the person on the sheet the name matches (by name or alias), to be updated, or null to add.
     */
    private record ImportLine(String name, String grade, Integer terms, String contact, Person existing) {
    }

    /** How an import went: how many people it added and how many it updated. */
    public record ImportResult(int added, int updated) {
    }

    /**
     * Import people: each non-blank line is name,grade,terms,contact (terms and contact may be absent
     * or blank; a blank grade is the sheet's default grade). A line whose name matches a person on the sheet (by name or alias, as names are
     * compared) updates that person as the edit form would: their grade from the sheet's today, and
     * their terms and contact when the line gives them. Other lines add a person as the person form
     * would. One change: every line is first held to the forms' rules (a new name already used on the
     * tree or repeated within the paste, a person matched twice, or a contact another person has or
     * repeated within the paste, is refused), and if any is refused (422/409) nothing is changed and
     * nothing is written; otherwise every line is applied in order.
     */
    @Transactional
    public ImportResult importPeople(String sheetId, String user, String text) {
        Sheet sheet = sheets.load(sheetId, user);
        String defaultGrade = sheet.getDefaultGrade();
        List<String> lines = text == null ? List.of() : text.lines().filter(l -> !l.isBlank()).toList();
        if (lines.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, "Paste at least one line");
        }
        Set<String> tree = treeKeys(sheetId);
        Set<String> names = new java.util.HashSet<>();
        Set<Long> matched = new java.util.HashSet<>();
        Set<String> contacts = new java.util.HashSet<>();
        List<ImportLine> parsed = new ArrayList<>();
        int n = 0;
        for (String line : lines) {
            n++;
            String[] parts = line.split(",", -1);
            if (parts.length < 2 || parts.length > 4) {
                throw invalidLine(n, "needs name,grade,terms,contact");
            }
            String name = parts[0];
            if (name.isBlank() || name.trim().length() > 200) {
                throw invalidLine(n, "the name must be given, at most 200 characters");
            }
            String grade = parts[1].isBlank() ? defaultGrade : parts[1].trim();
            if (!sheet.hasGrade(grade)) {
                throw invalidLine(n, "the grade must be one of the sheet's grades");
            }
            Integer terms = null;
            if (parts.length > 2 && !parts[2].isBlank()) {
                String t = parts[2].trim();
                if (!t.matches("\\d{1,5}") || Integer.parseInt(t) > 36500) {
                    throw invalidLine(n, "the terms must be whole days, 0 to 36500");
                }
                terms = Integer.parseInt(t);
            }
            String contact = parts.length > 3 ? parts[3] : null;
            if (contact != null && contact.length() > 200) {
                throw invalidLine(n, "the contact is too long");
            }
            String key = Person.keyOf(name);
            if (!names.add(key) || tree.contains(key)) {
                throw nameInUse();
            }
            Person existing = people.findOneGoingBy(sheetId, key).orElse(null);
            if (existing != null) {
                // the edit form refuses a person whose name or alias clashes with the tree
                if (!matched.add(existing.getId()) || existing.nameKeys().stream().anyMatch(tree::contains)) {
                    throw nameInUse();
                }
            }
            String contactKey = Person.contactOf(contact);
            if (contactKey != null) {
                boolean taken = existing == null
                        ? people.existsBySheetIdAndContact(sheetId, contactKey)
                        : people.existsBySheetIdAndContactAndIdNot(sheetId, contactKey, existing.getId());
                if (!contacts.add(contactKey) || taken) {
                    throw contactInUse();
                }
            }
            // a retired grade cannot be chosen: only a person already on it may keep it
            if (sheet.isGradeRetired(grade)
                    && (existing == null || !grade.equals(existing.gradeOn(sheets.today(sheetId, user))))) {
                throw invalidLine(n, "grade " + grade + " is retired");
            }
            parsed.add(new ImportLine(name, grade, terms, contact, existing));
        }
        int added = 0;
        int updated = 0;
        for (ImportLine p : parsed) {
            if (p.existing() == null) {
                add(sheetId, user, p.name(), p.grade(), p.terms(), p.contact());
                added++;
            } else {
                Person e = people.findByIdAndSheetId(p.existing().getId(), sheetId).orElseThrow();
                update(sheetId, user, e.getId(), e.getVersion(), e.getName(), p.grade(), null,
                        p.terms() != null ? p.terms() : e.getTerms(),
                        Person.contactOf(p.contact()) != null ? p.contact() : e.getContact());
                updated++;
            }
        }
        return new ImportResult(added, updated);
    }

    private static ResponseStatusException noSuchGrade(String grade) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "No such grade: " + grade);
    }

    private static ResponseStatusException gradeRetired(String grade) {
        return new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, "Grade " + grade + " is retired");
    }

    private static ResponseStatusException invalidLine(int n, String why) {
        return new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, "Line " + n + ": " + why);
    }

    /**
     * Save an edit: the name, and the grade from a date (null: the sheet's today), keeping the grades
     * already recorded. A grade left as the person holds it on the sheet's today, with no from-date,
     * records nothing.
     */
    @Transactional
    public Person update(String sheetId, String user, long id, long version, String name, String grade,
            LocalDate gradeFrom, Integer terms, String contact) {
        Person p = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        return update(sheetId, user, id, version, name, grade, gradeFrom, terms, contact, p.getTags());
    }

    /** Save an edit, as {@link #update(String, String, long, long, String, String, LocalDate, Integer, String)}, with the person's tags (comma separated; blank: none). */
    @Transactional
    public Person update(String sheetId, String user, long id, long version, String name, String grade,
            LocalDate gradeFrom, Integer terms, String contact, String tags) {
        return update(sheetId, user, id, version, name, grade, gradeFrom, terms, null, contact, tags);
    }

    /**
     * Save an edit, as {@link #update(String, String, long, long, String, String, LocalDate, Integer, String, String)},
     * with the terms recorded from a date (null: from the beginning of time), keeping the dated terms
     * already recorded (one recorded from the same date is replaced).
     */
    @Transactional
    public Person update(String sheetId, String user, long id, long version, String name, String grade,
            LocalDate gradeFrom, Integer terms, LocalDate termsFrom, String contact, String tags) {
        LocalDate today = sheets.today(sheetId, user);
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        if (person.getVersion() != version) {
            throw editedMeanwhile();
        }
        if (!sheets.load(sheetId, user).hasGrade(grade)) {
            throw noSuchGrade(grade);
        }
        // a retired grade cannot be chosen; a person on it keeps it by leaving it as it is, with no from-date
        if ((gradeFrom != null || !grade.equals(person.gradeOn(today)))
                && sheets.load(sheetId, user).isGradeRetired(grade)) {
            throw gradeRetired(grade);
        }
        if (people.existsBySheetIdAndNameKeyAndIdNot(sheetId, Person.keyOf(name), id)
                || people.existsAlias(sheetId, Person.keyOf(name))) {
            throw nameInUse();
        }
        // a person clashing with another sheet of the tree is refused every edit until the edit
        // renames them to a name that does not clash, and none of their aliases clashes
        Set<String> tree = treeKeys(sheetId);
        if (tree.contains(Person.keyOf(name))
                || person.getAliasKeys().stream().anyMatch(tree::contains)) {
            throw nameInUse();
        }
        String contactKey = Person.contactOf(contact);
        if (contactKey != null && people.existsBySheetIdAndContactAndIdNot(sheetId, contactKey, id)) {
            throw contactInUse();
        }
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        person.setName(name);
        boolean contactChanged = !Objects.equals(contactKey, person.getContact());
        person.setContact(contactKey);
        person.setTags(tags);
        boolean termsChanged = termsFrom == null
                // terms from the beginning of time are audited when they differ from those recorded
                // so, or from the terms in force on the sheet's today
                ? !Objects.equals(terms, person.getTerms()) || !Objects.equals(terms, person.termsOn(today))
                :person.getDatedTerms().stream().noneMatch(t -> t.getFrom().equals(termsFrom)
                        && Objects.equals(t.getTerms(), terms));
        person.setTermsFrom(termsFrom, terms);
        if (gradeFrom != null || !grade.equals(person.gradeOn(today))) {
            person.setGradeFrom(gradeFrom == null ? today : gradeFrom, grade);
        }
        Person edited = save(person);
        List<String> fields = new ArrayList<>(List.of("name=" + edited.getName(), "grade=" + edited.gradeOn(today)));
        if (termsChanged) {
            Integer inForce = edited.termsOn(today);
            fields.add("terms=" + (inForce == null ? "" : inForce));
        }
        if (contactChanged) {
            fields.add("contact=" + (edited.getContact() == null ? "" : edited.getContact()));
        }
        audit.change("PERSON_EDITED", sheetId, user, fields.toArray(String[]::new));
        rollup.audit(sheetId, user, before);
        return edited;
    }

    /**
     * Give the person a grade from the sheet's today, keeping everything else, exactly as saving the
     * person form with that grade (and no from-date) would: auditing PERSON_EDITED and how the figures
     * moved. Refused (412) when the person was saved since the given version.
     */
    @Transactional
    public Person grade(String sheetId, String user, long id, long version, String grade) {
        Person p = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        return update(sheetId, user, id, version, p.getName(), grade, null, p.getTerms(), p.getContact(), p.getTags());
    }

    /**
     * Give the selected people a grade from a date (null: the sheet's today), in list order, each exactly as saving the person form with that grade and date would:
     * auditing PERSON_EDITED and how the figures moved. Refused (404), changing nothing, when one of
     * them is not on the sheet. Returns how many were changed.
     */
    @Transactional
    public int bulkGrade(String sheetId, String user, List<Long> ids, String grade, LocalDate from) {
        sheets.load(sheetId, user);
        Set<Long> selected = new LinkedHashSet<>(ids);
        List<Person> chosen = people.findBySheetIdOrderByListPositionAscIdAsc(sheetId).stream()
                .filter(p -> selected.contains(p.getId()))
                .toList();
        if (chosen.size() != selected.size()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person");
        }
        if (settings.isViewer(sheetId, user) || sheets.isArchived(sheetId)) {
            // a viewer's press, or any on an archived sheet, goes through with nothing done: no one is graded
            return 0;
        }
        for (Person p : chosen) {
            update(sheetId, user, p.getId(), p.getVersion(), p.getName(), grade, from, p.getTerms(), p.getContact());
        }
        return chosen.size();
    }

    /**
     * A steward merges one grade into another: every person whose grade in force on the sheet's today
     * is {@code from} is given {@code into} from the sheet's today, in list order, each exactly as
     * saving the person form with that grade would (PERSON_EDITED and how the figures moved), after
     * GRADE_MERGED; the merge is retroactive, so every grade record of theirs on {@code from}, whatever
     * its date, then becomes {@code into} (frozen figures and those bound by a statement are kept);
     * then how the sheet's figures moved over the whole merge is audited. Refused (403) for anyone but a steward, (400) for a grade that is not A, B or C, and (409) for the same grade
     * twice. Returns how many people were given the other grade.
     */
    @Transactional
    public int mergeGrade(String sheetId, String user, String from, String into) {
        LocalDate today = sheets.today(sheetId, user);
        if (settings.roleOf(sheetId, user) != net.officefloor.hq.app.settings.Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only a steward can merge grades");
        }
        Sheet sheet = sheets.load(sheetId, user);
        if (!sheet.hasGrade(from) || !sheet.hasGrade(into)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No such grade.");
        }
        if (from.equals(into)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A grade cannot be merged into itself");
        }
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        audit.change("GRADE_MERGED", sheetId, user, "from=" + from, "into=" + into);
        List<Person> on = people.findBySheetIdOrderByListPositionAscIdAsc(sheetId).stream()
                .filter(p -> from.equals(p.gradeOn(today)))
                .toList();
        for (Person p : on) {
            update(sheetId, user, p.getId(), p.getVersion(), p.getName(), into, null, p.getTerms(), p.getContact());
            // the merge is retroactive: every grade record of theirs on the merged grade becomes the other
            Person moved = people.findByIdAndSheetId(p.getId(), sheetId).orElseThrow();
            moved.regrade(from, into);
            save(moved);
        }
        rollup.audit(sheetId, user, before);
        return on.size();
    }

    /**
     * Retire the selected people from a date (null: the sheet's today), in list order, each exactly as
     * the row's retire would: auditing PERSON_RETIRED and how the figures moved. Refused (404),
     * changing nothing, when one of them is not on the sheet. Returns how many were retired.
     */
    @Transactional
    public int bulkRetire(String sheetId, String user, List<Long> ids, LocalDate from) {
        sheets.load(sheetId, user);
        Set<Long> selected = new LinkedHashSet<>(ids);
        List<Person> chosen = people.findBySheetIdOrderByListPositionAscIdAsc(sheetId).stream()
                .filter(p -> selected.contains(p.getId()))
                .toList();
        if (chosen.size() != selected.size()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person");
        }
        if (settings.isViewer(sheetId, user) || sheets.isArchived(sheetId)) {
            // a viewer's press, or any on an archived sheet, goes through with nothing done: no one is retired
            return 0;
        }
        for (Person p : chosen) {
            retire(sheetId, user, p.getId(), from);
        }
        return chosen.size();
    }

    /**
     * Hold the selected people from a date (null: the sheet's today) to a date (null: open-ended), in
     * list order, each exactly as the row's hold would: auditing PERSON_HELD and how the figures moved.
     * Refused (404), changing nothing, when one of them is not on the sheet, and (400) when the hold
     * ends before it starts. Returns how many were held.
     */
    @Transactional
    public int bulkHold(String sheetId, String user, List<Long> ids, LocalDate from, LocalDate to) {
        sheets.load(sheetId, user);
        Set<Long> selected = new LinkedHashSet<>(ids);
        List<Person> chosen = people.findBySheetIdOrderByListPositionAscIdAsc(sheetId).stream()
                .filter(p -> selected.contains(p.getId()))
                .toList();
        if (chosen.size() != selected.size()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person");
        }
        if (settings.isViewer(sheetId, user) || sheets.isArchived(sheetId)) {
            // a viewer's press, or any on an archived sheet, goes through with nothing done: no one is held
            return 0;
        }
        LocalDate start = from == null ? sheets.today(sheetId, user) : from;
        if (to != null && to.isBefore(start)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A hold cannot end before it starts");
        }
        for (Person p : chosen) {
            hold(sheetId, user, p.getId(), from, to);
        }
        return chosen.size();
    }

    /**
     * Move the person one place up (towards the top) or down the list, swapping places with the
     * person there, auditing PERSON_MOVED with their new place (counting from 1). Refused (422),
     * changing nothing, for the top person moving up or the bottom one moving down.
     */
    @Transactional
    public void move(String sheetId, String user, long id, boolean up) {
        sheets.load(sheetId, user);
        List<Person> listed = people.findBySheetIdOrderByListPositionAscIdAsc(sheetId);
        int at = -1;
        for (int i = 0; i < listed.size(); i++) {
            if (listed.get(i).getId() == id) {
                at = i;
            }
        }
        if (at < 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person");
        }
        int to = up ? at - 1 : at + 1;
        if (to < 0 || to >= listed.size()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT,
                    up ? "The top person cannot move up" : "The bottom person cannot move down");
        }
        Person moving = listed.get(at);
        Person other = listed.get(to);
        long mine = moving.getListPosition();
        long theirs = other.getListPosition();
        if (mine == theirs) {
            // tied places (listed by id): renumber the list so each has its own place
            for (int i = 0; i < listed.size(); i++) {
                people.placeAt(listed.get(i).getId(), i + 1L);
            }
            mine = at + 1L;
            theirs = to + 1L;
        }
        people.placeAt(moving.getId(), theirs);
        people.placeAt(other.getId(), mine);
        audit.change("PERSON_MOVED", sheetId, user, "name=" + moving.getName(), "position=" + (to + 1));
    }

    /** The sheet's today: the date whose grade in force a person's row shows. */
    @Transactional
    public LocalDate today(String sheetId, String user) {
        return sheets.today(sheetId, user);
    }

    /** Retire the person from a date; a missing date takes the sheet's today. */
    @Transactional
    public Person retire(String sheetId, String user, long id, LocalDate from) {
        LocalDate today = sheets.today(sheetId, user);
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        person.retire(from == null ? today : from);
        Person retired = save(person);
        audit.change("PERSON_RETIRED", sheetId, user, "name=" + retired.getName(),
                "from=" + retired.getRetiredFrom());
        rollup.audit(sheetId, user, before);
        return retired;
    }

    /**
     * Unretire the person on the sheet's today: their retirement is kept as a past one (from its date
     * to today), auditing PERSON_UNRETIRED and how the figures moved. Refused (409), changing
     * nothing, when the person is not retired.
     */
    @Transactional
    public Person unretire(String sheetId, String user, long id) {
        LocalDate today = sheets.today(sheetId, user);
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        if (!person.isRetired()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, person.getName() + " is not retired");
        }
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        person.unretire(today);
        Person unretired = save(person);
        audit.change("PERSON_UNRETIRED", sheetId, user, "name=" + unretired.getName(), "on=" + today);
        rollup.audit(sheetId, user, before);
        return unretired;
    }

    /**
     * Put a hold on the person from a date (null: the sheet's today) to a date (null: open-ended),
     * auditing PERSON_HELD and how the figures moved. Refused (400) when it ends before it starts.
     */
    @Transactional
    public Person hold(String sheetId, String user, long id, LocalDate from, LocalDate to) {
        LocalDate today = sheets.today(sheetId, user);
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        LocalDate start = from == null ? today : from;
        if (to != null && to.isBefore(start)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A hold cannot end before it starts");
        }
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        person.addHold(start, to);
        Person saved = save(person);
        audit.change("PERSON_HELD", sheetId, user, "name=" + saved.getName(), "from=" + start);
        rollup.audit(sheetId, user, before);
        return saved;
    }

    /**
     * A steward flags the person with a reason until a date (inclusive; null: the sheet's today),
     * auditing PERSON_FLAGGED. While the sheet's today is on or before that date only a steward may
     * open a claim of theirs. Refused (403) for anyone but a steward, (422) for a blank reason.
     */
    @Transactional
    public Person flag(String sheetId, String user, long id, String reason, LocalDate until) {
        LocalDate today = sheets.today(sheetId, user);
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        if (settings.roleOf(sheetId, user) != net.officefloor.hq.app.settings.Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only a steward can flag a person");
        }
        String r = reason == null ? "" : reason.trim();
        if (r.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, "A flag needs a reason");
        }
        LocalDate end = until == null ? today : until;
        person.flag(r, end);
        Person saved = save(person);
        audit.change("PERSON_FLAGGED", sheetId, user, "name=" + saved.getName(), "reason=" + r, "until=" + end);
        return saved;
    }

    /**
     * Set the person's approver, a user name stored trimmed (blank: none), auditing APPROVER_SET. That
     * user may approve or reject the person's PENDING claims as a steward may.
     */
    @Transactional
    public Person setApprover(String sheetId, String user, long id, String approver) {
        sheets.load(sheetId, user);
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        String a = approver == null ? "" : approver.trim();
        person.setApprover(a.isEmpty() ? null : a);
        Person saved = save(person);
        audit.change("APPROVER_SET", sheetId, user, "name=" + saved.getName(), "user=" + a);
        return saved;
    }

    /**
     * Give the person an alias, stored trimmed, auditing PERSON_ALIAS_ADDED. Refused (422) when blank,
     * and (409) when it equals, as names are compared, any name or alias on the sheet.
     */
    @Transactional
    public Person addAlias(String sheetId, String user, long id, String alias) {
        sheets.load(sheetId, user);
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        if (alias == null || alias.isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, "An alias cannot be blank");
        }
        String key = Person.keyOf(alias);
        if (people.existsBySheetIdAndNameKey(sheetId, key) || people.existsAlias(sheetId, key)
                || treeKeys(sheetId).contains(key)) {
            throw nameInUse();
        }
        person.addAlias(alias);
        Person saved = save(person);
        audit.change("PERSON_ALIAS_ADDED", sheetId, user, "name=" + saved.getName(), "alias=" + alias.trim());
        return saved;
    }

    /**
     * The compared forms of every name and alias used on the other sheets of the sheet's tree (its
     * ancestors and the descendants of its topmost ancestor, among the sheets that exist).
     */
    @Transactional(readOnly = true)
    public Set<String> treeKeys(String sheetId) {
        Set<String> keys = new java.util.HashSet<>();
        for (String other : sheets.treeOthers(sheetId)) {
            people.findBySheetIdOrderByListPositionAscIdAsc(other).forEach(p -> keys.addAll(p.nameKeys()));
        }
        return keys;
    }

    /** The ids of the sheet's people whose name or an alias is used on another sheet of its tree. */
    @Transactional(readOnly = true)
    public Set<Long> clashing(String sheetId, List<Person> onSheet) {
        Set<String> tree = treeKeys(sheetId);
        Set<Long> ids = new java.util.HashSet<>();
        if (tree.isEmpty()) {
            return ids;
        }
        for (Person p : onSheet) {
            if (p.nameKeys().stream().anyMatch(tree::contains)) {
                ids.add(p.getId());
            }
        }
        return ids;
    }

    /** Save, refusing a name another person took meanwhile (the store's unique constraint). */
    private Person save(Person person) {
        try {
            return people.saveAndFlush(person);
        } catch (DataIntegrityViolationException e) {
            throw nameInUse();
        } catch (ObjectOptimisticLockingFailureException e) {
            throw editedMeanwhile();
        }
    }

    /** The person was saved by someone else since the editor loaded it. */
    private static ResponseStatusException editedMeanwhile() {
        return new ResponseStatusException(HttpStatus.PRECONDITION_FAILED,
                "The person was changed by someone else since the editor loaded it");
    }

    /** Another person on the sheet already has the contact. */
    private static ResponseStatusException contactInUse() {
        return new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, "That contact is already in use on the sheet");
    }

    private static ResponseStatusException nameInUse() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "That name is already in use on the sheet");
    }
}
