package net.officefloor.hq.app.people;

import net.officefloor.hq.app.claims.SheetTag;
import net.officefloor.hq.app.claims.SheetTagRepository;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.dao.DataIntegrityViolationException;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.access.AccessService;
import net.officefloor.hq.app.claims.Rollup;
import net.officefloor.hq.app.grades.GradeService;
import net.officefloor.hq.app.sheet.SheetParents;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * The people kept on each sheet, listed by their position (a new person goes to the end). A person's name is unique on the
 * sheet (without regard to case or surrounding spaces): a name already in use is refused (409).
 * An edit names the version of the person it loaded: once someone else has saved the person since,
 * it is refused (412). Nor may a name or alias be one any other sheet of the sheet's tree (its
 * ancestors and its descendants) already uses as a name or alias (409). People who already clash
 * so are kept, shown as clashing, and every edit of them is refused until it renames them to a
 * name that does not clash (with no clashing alias left).
 */
@Service
public class PersonService {

    private final PersonRepository people;
    private final SheetService sheets;
    private final Audit audit;
    private final Rollup rollup;
    private final PersonPatronRepository patrons;
    private final PersonWatchRepository watches;
    private final PersonAliasRepository aliases;
    private final SheetParents tree;
    private final SheetTagRepository sheetTags;
    private final AccessService access;
    private final GradeService grades;

    public PersonService(PersonRepository people, SheetService sheets, Audit audit, Rollup rollup,
            PersonPatronRepository patrons, PersonWatchRepository watches, PersonAliasRepository aliases,
            SheetParents tree, SheetTagRepository sheetTags, AccessService access, GradeService grades) {
        this.grades = grades;
        this.access = access;
        this.sheetTags = sheetTags;
        this.tree = tree;
        this.people = people;
        this.aliases = aliases;
        this.watches = watches;
        this.patrons = patrons;
        this.sheets = sheets;
        this.audit = audit;
        this.rollup = rollup;
    }

    @Transactional(readOnly = true)
    public List<Person> list(String sheetId) {
        return people.findBySheetIdOrderByPositionAscIdAsc(sheetId);
    }

    /** The sheet's today. */
    public LocalDate today(String sheetId) {
        return sheets.today(sheetId);
    }

    @Transactional
    public Person add(String sheetId, String user, String name, String grade, Integer terms) {
        return add(sheetId, user, name, grade, terms, null);
    }

    /** Adds a person with a contact (null: none); a contact another person on the sheet has is refused (409). */
    @Transactional
    public Person add(String sheetId, String user, String name, String grade, Integer terms, String contact) {
        return add(sheetId, user, name, grade, terms, contact, List.of());
    }

    /** Adds a person with a contact (null: none) and tags (normalised; empty: none). */
    @Transactional
    public Person add(String sheetId, String user, String name, String grade, Integer terms, String contact,
            List<String> tags) {
        return add(sheetId, user, name, grade, terms, null, contact, tags);
    }

    /**
     * Adds a person whose terms apply from {@code termsFrom} (yyyy-mm-dd; null or blank: from the
     * beginning of time).
     */
    @Transactional
    public Person add(String sheetId, String user, String name, String grade, Integer terms, String termsFrom,
            String contact, List<String> tags) {
        String tFrom = termsFrom == null ? "" : termsFrom.strip();
        LocalDate termsFromDate = tFrom.isEmpty() ? null : parseDate(tFrom);
        sheets.load(sheetId);
        requireFree(sheetId, name, null);
        requireContactFree(sheetId, contact, null);
        // a retired grade cannot be chosen for a new person
        grades.requireChoosable(sheetId, grade);
        Rollup.Snapshot before = rollup.snapshot(sheetId);
        Person person = new Person(sheetId, name, grade, sheets.today(sheetId));
        if (termsFromDate == null) {
            person.setTerms(terms);
        } else {
            person.recordTerms(terms, termsFromDate);
        }
        person.setContact(contact);
        person.setTags(tags);
        // a new person goes to the end of the list
        person.setPosition(people.maxPosition(sheetId) + 1);
        Person added = save(person);
        keepTags(sheetId, added);
        Integer shownTerms = termsFromDate == null ? terms : added.termsOn(sheets.today(sheetId));
        record("PERSON_ADDED", user, added, (shownTerms == null ? "" : " terms=" + shownTerms)
                + (added.getContact() == null ? "" : " contact=" + added.getContact()));
        rollup.recordChanges(sheetId, user, before);
        return added;
    }

    /**
     * Swaps the person with the one above ({@code up}) or below them in the list, recording
     * PERSON_MOVED with their new position (counting from 1). The top person cannot move up nor
     * the bottom one down (409). Positions are renumbered 1..n in list order as they are swapped.
     */
    @Transactional
    public void move(String sheetId, String user, long personId, String direction) {
        boolean up;
        if ("up".equals(direction)) {
            up = true;
        } else if ("down".equals(direction)) {
            up = false;
        } else {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "direction is up or down");
        }
        // the sheet's row is locked so two moves on the sheet take turns
        sheets.lock(sheetId);
        List<Person> list = new ArrayList<>(people.findBySheetIdOrderByPositionAscIdAsc(sheetId));
        int at = -1;
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).getId() == personId) {
                at = i;
            }
        }
        if (at < 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person");
        }
        int to = up ? at - 1 : at + 1;
        if (to < 0 || to >= list.size()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    up ? "the top person cannot move up" : "the bottom person cannot move down");
        }
        Person moved = list.get(at);
        list.set(at, list.get(to));
        list.set(to, moved);
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).getPosition() != i + 1) {
                people.setPosition(list.get(i).getId(), i + 1);
            }
        }
        audit.recordOnCommit("PERSON_MOVED sheet=" + sheetId + " by=" + user
                + " name=" + moved.getName() + " position=" + (to + 1));
    }

    /** Refuses, as {@link #add} would, a name or contact a new person on the sheet may not have (409). */
    @Transactional
    public void requireAddable(String sheetId, String name, String contact) {
        requireFree(sheetId, name, null);
        requireContactFree(sheetId, contact, null);
    }

    /**
     * Refuses, as {@link #update} would, giving the person that name and contact (null: none): a
     * name used elsewhere or a clashing alias (409), a contact another person has (409).
     */
    @Transactional(readOnly = true)
    public void requireEditable(String sheetId, long personId, String name, String contact) {
        requireFree(sheetId, name, personId);
        for (PersonAlias a : aliases.findByPersonId(personId)) {
            if (usedInTree(sheetId, a.getAliasKey(), personId)) {
                throw nameInUse();
            }
        }
        requireContactFree(sheetId, contact, personId);
    }

    /** As the person form's edit, keeping the person's tags. */
    @Transactional
    public Person update(String sheetId, String user, long personId, Long version, String name,
            String grade, String gradeFrom, Integer terms, String contact) {
        return update(sheetId, user, personId, version, name, grade, gradeFrom, terms, contact, null);
    }

    /** As the person form's edit, giving the person these tags (normalised; null: keep theirs). */
    @Transactional
    public Person update(String sheetId, String user, long personId, Long version, String name,
            String grade, String gradeFrom, Integer terms, String contact, List<String> tags) {
        return update(sheetId, user, personId, version, name, grade, gradeFrom, terms, null, contact, tags, false);
    }

    /**
     * As the person form's edit: the terms are recorded from {@code termsFrom} (yyyy-mm-dd), keeping
     * those already recorded (one for the same from-date is replaced); with no from-date (null or
     * blank) from the beginning of time, as before.
     */
    @Transactional
    public Person update(String sheetId, String user, long personId, Long version, String name,
            String grade, String gradeFrom, Integer terms, String termsFrom, String contact, List<String> tags) {
        return update(sheetId, user, personId, version, name, grade, gradeFrom, terms, termsFrom, contact, tags, true);
    }

    /**
     * The edit itself. {@code asShown}: the terms were entered against those the row shows (in force
     * on the sheet's today), so undated terms count as changed when they differ from those; otherwise
     * (a save keeping the person's stored terms) only when they differ from those stored.
     */
    private Person update(String sheetId, String user, long personId, Long version, String name,
            String grade, String gradeFrom, Integer terms, String termsFrom, String contact, List<String> tags,
            boolean asShown) {
        Person person = people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        if (version == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "version required");
        }
        if (person.getVersion() != version) {
            // someone else saved the person after this editor loaded it
            throw stale();
        }
        requireFree(sheetId, name, person.getId());
        // a person whose alias clashes across the tree cannot be edited until it no longer does
        for (PersonAlias a : aliases.findByPersonId(person.getId())) {
            if (usedInTree(sheetId, a.getAliasKey(), person.getId())) {
                throw nameInUse();
            }
        }
        requireContactFree(sheetId, contact, person.getId());
        LocalDate today = sheets.today(sheetId);
        String from = gradeFrom == null ? "" : gradeFrom.strip();
        LocalDate fromDate = from.isEmpty() ? today : parseDate(from);
        String tFrom = termsFrom == null ? "" : termsFrom.strip();
        LocalDate termsFromDate = tFrom.isEmpty() ? null : parseDate(tFrom);
        // a save leaving the grade as the row showed it, with no from-date, records no grade
        boolean gradeChosen = !(from.isEmpty() && grade.equals(person.gradeOn(today)));
        if (gradeChosen) {
            // a retired grade cannot be chosen in an edit; people already on it keep it
            grades.requireChoosable(sheetId, grade);
        }
        Rollup.Snapshot before = rollup.snapshot(sheetId);
        person.setName(name);
        if (gradeChosen) {
            person.recordGrade(grade, fromDate, today);
        }
        // dated terms are always recorded; undated ones only when they differ from those stored
        boolean termsChanged;
        if (termsFromDate != null) {
            termsChanged = true;
            person.recordTerms(terms, termsFromDate);
        } else {
            termsChanged = !Objects.equals(terms, person.getTerms())
                    || (asShown && !Objects.equals(terms, person.termsOn(today)));
            person.setTerms(terms);
        }
        // the contact is recorded only when it differs from the one stored
        boolean contactChanged = !Objects.equals(Person.contactOf(contact), person.getContact());
        person.setContact(contact);
        if (tags != null) {
            person.setTags(tags);
        }
        Person edited = save(person);
        keepTags(sheetId, edited);
        record("PERSON_EDITED", user, edited, (termsChanged ? " terms=" + Objects.toString(edited.termsOn(today), "") : "")
                + (contactChanged ? " contact=" + (edited.getContact() == null ? "" : edited.getContact()) : ""));
        rollup.recordChanges(sheetId, user, before);
        return edited;
    }

    /**
     * The row's grade select: gives the person {@code grade} from the sheet's today exactly as the
     * person form would, keeping their name, terms, contact and tags (PERSON_EDITED and the rollup
     * lines that move). Refused as the form's save would be: a version no longer current (412), a
     * clashing name (409).
     */
    @Transactional
    public Person inlineGrade(String sheetId, String user, long personId, Long version, String grade) {
        Person person = people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        return update(sheetId, user, personId, version, person.getName(), grade, "", person.getTerms(),
                person.getContact());
    }

    /**
     * Gives the selected people {@code grade} from {@code fromText} (blank: the sheet's today),
     * each in list order (by position) exactly as the person form would, keeping their name
     * and terms: each records its PERSON_EDITED and the rollup lines that move. All or nothing: a
     * from-date that is not yyyy-mm-dd is refused (400) before anyone changes. A selected id not
     * on the sheet is skipped. Returns how many were changed.
     */
    @Transactional
    public int bulkGrade(String sheetId, String user, List<Long> personIds, String grade, String fromText) {
        String from = fromText == null ? "" : fromText.strip();
        if (!from.isEmpty()) {
            parseDate(from);
        }
        Set<Long> selected = Set.copyOf(personIds);
        int changed = 0;
        for (Person person : people.findBySheetIdOrderByPositionAscIdAsc(sheetId)) {
            if (!selected.contains(person.getId())) {
                continue;
            }
            update(sheetId, user, person.getId(), person.getVersion(), person.getName(), grade, from,
                    person.getTerms(), person.getContact());
            changed++;
        }
        return changed;
    }

    /**
     * A steward merges grade {@code from} into grade {@code into}: GRADE_MERGED is recorded, then
     * every person (in list order) whose grade in force on the sheet's today is {@code from} is
     * given {@code into} from the sheet's today exactly as the person form would (PERSON_EDITED
     * and the rollup lines that move); the merge is retroactive, so every grade record of theirs on
     * {@code from}, whatever its date, then becomes {@code into} (frozen figures and figures bound
     * by a statement are kept as they are); then the rollup lines the merge as a whole moved. Refused: anyone not a steward (403), a grade not one of the
     * sheet's (400), the same grade twice (409), a retired grade to merge into (409). Returns how
     * many people were changed.
     */
    @Transactional
    public int mergeGrade(String sheetId, String user, String fromGrade, String intoGrade) {
        access.refuseUnlessSteward(sheetId, user, "merge grades");
        String from = fromGrade == null ? "" : fromGrade.strip();
        String into = intoGrade == null ? "" : intoGrade.strip();
        if (!grades.isGrade(sheetId, from) || !grades.isGrade(sheetId, into)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "no such grade");
        }
        if (from.equals(into)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a grade cannot be merged into itself");
        }
        grades.requireChoosable(sheetId, into);
        sheets.load(sheetId);
        // the sheet stays locked until this transaction ends, so two merges take turns
        sheets.lock(sheetId);
        LocalDate today = sheets.today(sheetId);
        audit.recordOnCommit("GRADE_MERGED sheet=" + sheetId + " by=" + user + " from=" + from + " into=" + into);
        // the merge as a whole also records the figures it moved, after each person's own lines
        Rollup.Snapshot before = rollup.snapshot(sheetId);
        int changed = 0;
        for (Person person : people.findBySheetIdOrderByPositionAscIdAsc(sheetId)) {
            if (!from.equals(person.gradeOn(today))) {
                continue;
            }
            update(sheetId, user, person.getId(), person.getVersion(), person.getName(), into, "",
                    person.getTerms(), person.getContact());
            // retroactive: every grade record of theirs on the merged grade becomes the other
            Person moved = people.findByIdAndSheetId(person.getId(), sheetId).orElseThrow();
            if (moved.mergeGrade(from, into)) {
                save(moved);
            }
            changed++;
        }
        rollup.recordChanges(sheetId, user, before);
        return changed;
    }

    /**
     * Retires the selected people from {@code date} (blank: the sheet's today), each in list order
     * (by position) exactly as the row's retire would: each records its PERSON_RETIRED and the
     * rollup lines that move. All or nothing: a date that is not yyyy-mm-dd is refused (400) before
     * anyone changes. A selected id not on the sheet is skipped. Returns how many were retired.
     */
    @Transactional
    public int bulkRetire(String sheetId, String user, List<Long> personIds, String date) {
        String d = date == null ? "" : date.strip();
        if (!d.isEmpty()) {
            parseDate(d);
        }
        Set<Long> selected = Set.copyOf(personIds);
        int retired = 0;
        for (Person person : people.findBySheetIdOrderByPositionAscIdAsc(sheetId)) {
            if (!selected.contains(person.getId())) {
                continue;
            }
            retire(sheetId, user, person.getId(), d);
            retired++;
        }
        return retired;
    }

    /**
     * Holds the selected people from {@code fromText} (blank: the sheet's today) to {@code toText}
     * (blank: open ended), each in list order (by position) exactly as the row's hold would: each
     * records its PERSON_HELD and the rollup lines that move. All or nothing: a date that is not
     * yyyy-mm-dd, or a to-date before the from-date, is refused (400) before anyone changes. A
     * selected id not on the sheet is skipped. Returns how many were held.
     */
    @Transactional
    public int bulkHold(String sheetId, String user, List<Long> personIds, String fromText, String toText) {
        String f = fromText == null ? "" : fromText.strip();
        String t = toText == null ? "" : toText.strip();
        LocalDate from = f.isEmpty() ? sheets.today(sheetId) : parseDate(f);
        LocalDate to = t.isEmpty() ? null : parseDate(t);
        if (to != null && to.isBefore(from)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "the to-date is before the from-date");
        }
        Set<Long> selected = Set.copyOf(personIds);
        int held = 0;
        for (Person person : people.findBySheetIdOrderByPositionAscIdAsc(sheetId)) {
            if (!selected.contains(person.getId())) {
                continue;
            }
            hold(sheetId, user, person.getId(), f, t);
            held++;
        }
        return held;
    }

    /**
     * Retires the person from the date given (the sheet's today when blank); a date that is not
     * yyyy-mm-dd is refused (400). They count as retired at once, whatever the date; from the
     * day the date is reached their unbound OPEN and PENDING claims count in no live total.
     */
    @Transactional
    public Person retire(String sheetId, String user, long personId, String date) {
        Person person = people.lockByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        LocalDate from = retireDateOf(sheetId, date);
        // once the retirement date is reached their unbound OPEN and PENDING claims leave the live
        // totals, so the figures that move are recorded
        Rollup.Snapshot before = rollup.snapshot(sheetId);
        person.retireFrom(from, sheets.today(sheetId));
        Person retired = save(person);
        audit.recordOnCommit("PERSON_RETIRED sheet=" + sheetId + " by=" + user
                + " name=" + retired.getName() + " from=" + from);
        rollup.recordChanges(sheetId, user, before);
        return retired;
    }

    /**
     * Unretires a retired person on the sheet's today: they are no longer retired, and the
     * retirement is kept as a past one from its date to today. Anyone not retired is refused (422).
     * Their claims count in the live totals again, so the figures that move are recorded.
     */
    @Transactional
    public Person unretire(String sheetId, String user, long personId) {
        Person person = people.lockByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        if (!person.isRetired()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "the person is not retired");
        }
        LocalDate today = sheets.today(sheetId);
        Rollup.Snapshot before = rollup.snapshot(sheetId);
        person.unretire(today);
        Person saved = save(person);
        audit.recordOnCommit("PERSON_UNRETIRED sheet=" + sheetId + " by=" + user
                + " name=" + saved.getName() + " on=" + today);
        rollup.recordChanges(sheetId, user, before);
        return saved;
    }

    /**
     * Adds a hold on the person from {@code from} (blank: the sheet's today) to {@code to} (blank:
     * open ended); the hold ends on its to-date. While in force on the sheet's today the
     * person gets no cut in the pools; their claims still count in every total. A date that is not
     * yyyy-mm-dd, or a to-date before the from-date, is refused (400).
     */
    @Transactional
    public Person hold(String sheetId, String user, long personId, String fromText, String toText) {
        Person person = people.lockByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        String f = fromText == null ? "" : fromText.strip();
        String t = toText == null ? "" : toText.strip();
        LocalDate from = f.isEmpty() ? sheets.today(sheetId) : parseDate(f);
        LocalDate to = t.isEmpty() ? null : parseDate(t);
        if (to != null && to.isBefore(from)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "the to-date is before the from-date");
        }
        Rollup.Snapshot before = rollup.snapshot(sheetId);
        person.addHold(from, to, sheets.today(sheetId));
        Person saved = save(person);
        audit.recordOnCommit("PERSON_HELD sheet=" + sheetId
                + " by=" + user + " name=" + saved.getName() + " from=" + from);
        rollup.recordChanges(sheetId, user, before);
        return saved;
    }

    /**
     * A steward flags the person with {@code reason} until {@code until} (blank: the sheet's today),
     * replacing any flag: while the sheet's today is on or before that date only a steward may open
     * the person's claims. Not a steward: 403; a blank reason or an until-date that is not
     * yyyy-mm-dd: 400.
     */
    @Transactional
    public Person flag(String sheetId, String user, long personId, String reasonText, String untilText) {
        access.refuseUnlessSteward(sheetId, user, "flag a person");
        Person person = people.lockByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        String reason = reasonText == null ? "" : reasonText.strip();
        if (reason.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a flag needs a reason");
        }
        String u = untilText == null ? "" : untilText.strip();
        LocalDate until = u.isEmpty() ? sheets.today(sheetId) : parseDate(u);
        person.flag(reason, until);
        Person saved = save(person);
        audit.recordOnCommit("PERSON_FLAGGED sheet=" + sheetId + " by=" + user
                + " name=" + saved.getName() + " reason=" + reason + " until=" + until);
        return saved;
    }

    /**
     * Names the user who may approve or reject the person's PENDING claims as a steward may (blank:
     * none), written as APPROVER_SET. A name with spaces: 400; no such person: 404.
     */
    @Transactional
    public Person setApprover(String sheetId, String user, long personId, String approverText) {
        Person person = people.lockByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        String approver = approverText == null ? "" : approverText.strip();
        if (approver.chars().anyMatch(Character::isWhitespace)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a user name has no spaces");
        }
        person.setApprover(approver.isEmpty() ? null : approver);
        Person saved = save(person);
        audit.recordOnCommit("APPROVER_SET sheet=" + sheetId + " by=" + user
                + " name=" + saved.getName() + " user=" + approver);
        return saved;
    }

    /** Each person's patrons' names (by person id), sorted. */
    @Transactional(readOnly = true)
    public Map<Long, List<String>> patronNames(String sheetId) {
        Map<Long, String> names = new HashMap<>();
        for (Person person : people.findBySheetIdOrderByPositionAscIdAsc(sheetId)) {
            names.put(person.getId(), person.getName());
        }
        Map<Long, List<String>> result = new HashMap<>();
        for (PersonPatron link : patrons.findBySheetId(sheetId)) {
            String name = names.get(link.getPatronId());
            if (name != null) {
                result.computeIfAbsent(link.getPersonId(), id -> new ArrayList<>()).add(name);
            }
        }
        result.values().forEach(list -> list.sort(Comparator.naturalOrder()));
        return result;
    }

    /**
     * Each person's patrons with their shares (by person id), sorted by name: 100.00 split equally
     * among the patrons in the order they were named, each share rounded half to even to two
     * decimals, the remainder going to the first-named patron.
     */
    @Transactional(readOnly = true)
    public Map<Long, List<PersonView.PatronShareView>> patronShares(String sheetId) {
        Map<Long, String> names = new HashMap<>();
        Map<String, String> gradeOf = new HashMap<>();
        LocalDate today = sheets.today(sheetId);
        for (Person person : people.findBySheetIdOrderByPositionAscIdAsc(sheetId)) {
            names.put(person.getId(), person.getName());
            gradeOf.put(person.getName(), person.gradeOn(today));
        }
        Map<Long, List<String>> named = new HashMap<>();
        List<PersonPatron> links = new ArrayList<>(patrons.findBySheetId(sheetId));
        links.sort(Comparator.comparing(PersonPatron::getId));
        for (PersonPatron link : links) {
            String name = names.get(link.getPatronId());
            if (name != null) {
                named.computeIfAbsent(link.getPersonId(), id -> new ArrayList<>()).add(name);
            }
        }
        Map<Long, List<PersonView.PatronShareView>> result = new HashMap<>();
        java.math.BigDecimal hundred = new java.math.BigDecimal("100.00");
        named.forEach((personId, inOrder) -> {
            java.math.BigDecimal each = hundred.divide(java.math.BigDecimal.valueOf(inOrder.size()), 2,
                    java.math.RoundingMode.HALF_EVEN);
            java.math.BigDecimal remainder = hundred.subtract(each.multiply(java.math.BigDecimal.valueOf(inOrder.size())));
            List<PersonView.PatronShareView> shares = new ArrayList<>();
            for (int i = 0; i < inOrder.size(); i++) {
                java.math.BigDecimal share = i == 0 ? each.add(remainder) : each;
                shares.add(new PersonView.PatronShareView(inOrder.get(i), share.setScale(2).toPlainString(),
                        gradeOf.get(inOrder.get(i))));
            }
            shares.sort(Comparator.comparing(PersonView.PatronShareView::name));
            result.put(personId, shares);
        });
        return result;
    }

    /**
     * Names another person on the sheet as the person's patron. Naming themselves, or someone
     * already their patron, is refused (409); a patron not on the sheet is refused (404).
     */
    @Transactional
    public Person addPatron(String sheetId, String user, long personId, long patronId) {
        Person person = people.lockByIdAndSheetId(personId, sheetId)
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
            patrons.saveAndFlush(new PersonPatron(sheetId, person.getId(), patron.getId()));
        } catch (DataIntegrityViolationException raced) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "already a patron");
        }
        // backing is shown, not part of the rollup: no figure there moves
        audit.recordOnCommit("PATRON_ADDED sheet=" + sheetId + " by=" + user
                + " name=" + person.getName() + " patron=" + patron.getName());
        return person;
    }

    /** The person on the sheet with that name or alias, compared as names are. */
    @Transactional(readOnly = true)
    public Optional<Person> findByNameOrAlias(String sheetId, String name) {
        String key = Person.keyOf(name);
        return people.findBySheetIdAndNameKey(sheetId, key)
                .or(() -> aliases.findBySheetIdAndAliasKey(sheetId, key)
                        .flatMap(a -> people.findByIdAndSheetId(a.getPersonId(), sheetId)));
    }

    /** Each person's aliases (by person id), sorted as names are compared. */
    @Transactional(readOnly = true)
    public Map<Long, List<String>> aliasNames(String sheetId) {
        Map<Long, List<String>> result = new HashMap<>();
        aliases.findBySheetId(sheetId).stream()
                .sorted(Comparator.comparing(PersonAlias::getAliasKey).thenComparing(PersonAlias::getAlias))
                .forEach(a -> result.computeIfAbsent(a.getPersonId(), id -> new ArrayList<>()).add(a.getAlias()));
        return result;
    }

    /**
     * Gives the person another name they go by. A blank alias is refused (400); one equal, as names
     * are compared, to any name or alias on the sheet is refused (409).
     */
    @Transactional
    public Person addAlias(String sheetId, String user, long personId, String alias) {
        Person person = people.lockByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        if (alias == null || alias.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "an alias is required");
        }
        String key = Person.keyOf(alias);
        if (people.findBySheetIdAndNameKey(sheetId, key).isPresent()
                || aliases.findBySheetIdAndAliasKey(sheetId, key).isPresent()
                || usedInTree(sheetId, key, null)) {
            throw nameInUse();
        }
        PersonAlias added;
        try {
            added = aliases.saveAndFlush(new PersonAlias(sheetId, person.getId(), alias));
        } catch (DataIntegrityViolationException raced) {
            throw nameInUse();
        }
        audit.recordOnCommit("PERSON_ALIAS_ADDED sheet=" + sheetId + " by=" + user
                + " name=" + person.getName() + " alias=" + added.getAlias());
        return person;
    }

    /** The ids of the people on the sheet the user watches. */
    @Transactional(readOnly = true)
    public Set<Long> watchedBy(String sheetId, String user) {
        return watches.findBySheetIdAndUserName(sheetId, user).stream()
                .map(PersonWatch::getPersonId).collect(Collectors.toSet());
    }

    /**
     * Starts ({@code on}) or stops watching the person as the user. Asking for what already holds
     * changes nothing and records nothing.
     */
    @Transactional
    public Person watch(String sheetId, String user, long personId, boolean on) {
        Person person = people.lockByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        var existing = watches.findByPersonIdAndUserName(person.getId(), user);
        if (on && existing.isEmpty()) {
            watches.saveAndFlush(new PersonWatch(sheetId, person.getId(), user));
            audit.recordOnCommit("PERSON_WATCHED sheet=" + sheetId + " by=" + user + " name=" + person.getName());
        } else if (!on && existing.isPresent()) {
            watches.delete(existing.get());
            watches.flush();
            audit.recordOnCommit("PERSON_UNWATCHED sheet=" + sheetId + " by=" + user + " name=" + person.getName());
        }
        return person;
    }

    private LocalDate retireDateOf(String sheetId, String date) {
        String d = date == null ? "" : date.strip();
        if (d.isEmpty()) {
            return sheets.today(sheetId);
        }
        return parseDate(d);
    }

    /** A yyyy-mm-dd date; anything else is refused (400). */
    private static LocalDate parseDate(String d) {
        try {
            return LocalDate.parse(d);
        } catch (DateTimeParseException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "not a date: " + d);
        }
    }

    private void record(String event, String user, Person person, String extra) {
        audit.recordOnCommit(event + " sheet=" + person.getSheetId() + " by=" + user
                + " name=" + person.getName() + " grade=" + person.gradeOn(sheets.today(person.getSheetId()))
                + extra);
    }

    /**
     * Whether any person on another sheet of the sheet's tree (its ancestors and descendants),
     * other than {@code self}, has that name key as their name or one of their aliases.
     */
    @Transactional(readOnly = true)
    public boolean usedInTree(String sheetId, String key, Long self, Long alsoSelf) {
        for (String other : tree.treeOf(sheetId)) {
            if (people.findBySheetIdAndNameKey(other, key)
                    .filter(p -> !p.getId().equals(self) && !p.getId().equals(alsoSelf)).isPresent()
                    || aliases.findBySheetId(other).stream().anyMatch(a -> a.getAliasKey().equals(key)
                            && !a.getPersonId().equals(self) && !a.getPersonId().equals(alsoSelf))) {
                return true;
            }
        }
        return false;
    }

    public boolean usedInTree(String sheetId, String key, Long self) {
        for (String other : tree.treeOf(sheetId)) {
            if (people.findBySheetIdAndNameKey(other, key).filter(p -> !p.getId().equals(self)).isPresent()
                    || aliases.findBySheetIdAndAliasKey(other, key).filter(a -> !a.getPersonId().equals(self))
                            .isPresent()) {
                return true;
            }
        }
        return false;
    }

    /**
     * The ids of the people on the sheet who clash: their name or one of their aliases is used, as
     * a name or alias, on another sheet of the sheet's tree.
     */
    @Transactional(readOnly = true)
    public Set<Long> clashing(String sheetId) {
        Set<String> used = new HashSet<>();
        for (String other : tree.treeOf(sheetId)) {
            people.findBySheetIdOrderByPositionAscIdAsc(other).forEach(p -> used.add(p.getNameKey()));
            aliases.findBySheetId(other).forEach(a -> used.add(a.getAliasKey()));
        }
        Set<Long> result = new HashSet<>();
        if (used.isEmpty()) {
            return result;
        }
        for (Person person : people.findBySheetIdOrderByPositionAscIdAsc(sheetId)) {
            if (used.contains(person.getNameKey())) {
                result.add(person.getId());
            }
        }
        for (PersonAlias a : aliases.findBySheetId(sheetId)) {
            if (used.contains(a.getAliasKey())) {
                result.add(a.getPersonId());
            }
        }
        return result;
    }

    /**
     * Refuses a name another person on the sheet (not {@code self}) already has, or any alias, or
     * one any other sheet of its tree uses as a name or alias.
     */
    private void requireFree(String sheetId, String name, Long self) {
        if (usedInTree(sheetId, Person.keyOf(name), self)) {
            throw nameInUse();
        }
        if (aliases.findBySheetIdAndAliasKey(sheetId, Person.keyOf(name)).isPresent()) {
            throw nameInUse();
        }
        people.findBySheetIdAndNameKey(sheetId, Person.keyOf(name))
                .filter(other -> !other.getId().equals(self))
                .ifPresent(other -> {
                    throw nameInUse();
                });
    }

    /** Keeps the person's tags among the tags ever used on the sheet. */
    public void keepTags(String sheetId, Person person) {
        for (String tag : person.getTags()) {
            if (!sheetTags.existsBySheetIdAndTag(sheetId, tag)) {
                sheetTags.saveAndFlush(new SheetTag(sheetId, tag));
            }
        }
    }

    /** A contact (null: none) another person on the sheet has is refused (409). */
    private void requireContactFree(String sheetId, String contact, Long self) {
        String kept = Person.contactOf(contact);
        if (kept == null) {
            return;
        }
        people.findBySheetIdAndContact(sheetId, kept)
                .filter(other -> !other.getId().equals(self))
                .ifPresent(other -> {
                    throw new ResponseStatusException(HttpStatus.CONFLICT, "that contact is already in use");
                });
    }

    private Person save(Person person) {
        try {
            return people.saveAndFlush(person);
        } catch (ObjectOptimisticLockingFailureException raced) {
            // another user saved the person at the same moment: the version check refused it
            throw stale();
        } catch (DataIntegrityViolationException raced) {
            // another user took the name at the same moment: the unique index refused it
            throw nameInUse();
        }
    }

    private static ResponseStatusException stale() {
        return new ResponseStatusException(HttpStatus.PRECONDITION_FAILED,
                "the person was changed by someone else");
    }

    private static ResponseStatusException nameInUse() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "name already in use");
    }
}
