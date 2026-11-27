package net.officefloor.hq.app.person;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.AuditEvent;
import net.officefloor.hq.app.claim.ClaimService;
import net.officefloor.hq.app.claim.SheetTag;
import net.officefloor.hq.app.claim.SheetTagRepository;
import net.officefloor.hq.app.sheet.SheetParentRepository;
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
    private final SheetParentRepository parents;
    private final SheetTagRepository sheetTags;
    private final net.officefloor.hq.app.grade.GradeService grades;

    public PersonService(PersonRepository people, SheetService sheets, ApplicationEventPublisher events,
            RollupService rollup, PersonPatronRepository patrons, PersonWatchRepository watches,
            SheetParentRepository parents, SheetTagRepository sheetTags,
            net.officefloor.hq.app.grade.GradeService grades) {
        this.grades = grades;
        this.sheetTags = sheetTags;
        this.parents = parents;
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
        return people.findBySheetIdOrderByPositionAscIdAsc(sheetId);
    }

    @Transactional
    public Person add(String sheetId, String name, String grade, String user) {
        return add(sheetId, name, grade, null, null, user);
    }

    /** Add a person with their own terms in days (null: none) and contact (blank: none). */
    @Transactional
    public Person add(String sheetId, String name, String grade, Integer terms, String contact, String user) {
        return add(sheetId, name, grade, terms, contact, null, user);
    }

    /** As above, carrying tags (a comma separated text; null or blank: none). */
    @Transactional
    public Person add(String sheetId, String name, String grade, Integer terms, String contact, String tagText,
            String user) {
        return add(sheetId, name, grade, terms, null, contact, tagText, user);
    }

    /** As above, recording the terms from {@code termsFrom} (null: from the beginning of time). */
    @Transactional
    public Person add(String sheetId, String name, String grade, Integer terms, LocalDate termsFrom, String contact,
            String tagText, String user) {
        return rollup.tracking(sheetId, user, () -> {
            sheets.get(sheetId);
            String trimmed = name.strip();
            requireUnique(sheetId, trimmed, null);
            String cleanContact = normalContact(contact);
            requireUniqueContact(sheetId, cleanContact, null);
            // A retired grade cannot be chosen for a new person.
            grades.requireChoosable(sheetId, grade);
            Person person = new Person(sheetId, trimmed, grade);
            if (termsFrom != null) {
                person.setTermsFrom(termsFrom, terms);
            } else {
                person.setTerms(terms);
            }
            Integer termsToday = person.termsOn(sheets.today(sheetId));
            person.setContact(cleanContact);
            person.setTags(ClaimService.cleanTags(tagText));
            recordTags(sheetId, person.getTags());
            // A new person goes to the end of the list.
            person.setPosition(people.maxPosition(sheetId) + 1);
            Person saved = people.save(person);
            audit("PERSON_ADDED", sheetId, user, saved, termsToday != null ? "terms=" + termsToday : null,
                    cleanContact != null ? "contact=" + cleanContact : null);
            return saved;
        });
    }

    @Transactional
    public Person update(String sheetId, Long id, String name, String grade, LocalDate gradeFrom, Integer terms,
            String contact, String user, Long version) {
        return update(sheetId, id, name, grade, gradeFrom, terms, contact, null, true, user, version);
    }

    /**
     * Record the grade for the person from the sheet's today, keeping everything else as it is, exactly as
     * saving the person form with a blank from-date would (PERSON_EDITED and the rollup lines).
     */
    @Transactional
    public Person regrade(String sheetId, Long id, String grade, String user) {
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        // The terms are kept exactly as recorded (dated ones too), so they are not on the audit line.
        return update(sheetId, id, person.getName(), grade, null, person.getTerms(), null, true, person.getContact(),
                null, true, user, null);
    }

    /** Every grade record of the person on {@code from} becomes {@code into}; writes no audit line itself. */
    @Transactional
    public void replaceGrade(String sheetId, Long id, String from, String into) {
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        person.replaceGrade(from, into);
        people.saveAndFlush(person);
    }

    /**
     * As above, setting the person's tags (a comma separated text; null or blank: none) unless
     * {@code keepTags}.
     */
    @Transactional
    public Person update(String sheetId, Long id, String name, String grade, LocalDate gradeFrom, Integer terms,
            String contact, String tagText, boolean keepTags, String user, Long version) {
        return update(sheetId, id, name, grade, gradeFrom, terms, null, contact, tagText, keepTags, user, version);
    }

    /**
     * As above, recording the terms (null: none) from {@code termsFrom}, keeping the ones recorded from other
     * dates and replacing any recorded from that same date; a null {@code termsFrom} records them from the
     * beginning of time.
     */
    @Transactional
    public Person update(String sheetId, Long id, String name, String grade, LocalDate gradeFrom, Integer terms,
            LocalDate termsFrom, String contact, String tagText, boolean keepTags, String user, Long version) {
        return update(sheetId, id, name, grade, gradeFrom, terms, termsFrom, false, contact, tagText, keepTags, user,
                version);
    }

    /** As above, leaving the terms as they are recorded when {@code keepTerms}. */
    private Person update(String sheetId, Long id, String name, String grade, LocalDate gradeFrom, Integer terms,
            LocalDate termsFrom, boolean keepTerms, String contact, String tagText, boolean keepTags, String user,
            Long version) {
        return rollup.tracking(sheetId, user, () -> {
            Person person = people.findByIdAndSheetId(id, sheetId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
            if (version != null && version != person.getVersion()) {
                throw new ObjectOptimisticLockingFailureException(Person.class, id);
            }
            String trimmed = name.strip();
            requireUnique(sheetId, trimmed, person.getId());
            // A person whose alias clashes across the sheet's tree may not be edited until it no longer does.
            for (String alias : person.getAliases()) {
                if (usedInTree(sheetId, alias, person.getId())) {
                    throw new ResponseStatusException(HttpStatus.CONFLICT, "Alias already in use in the sheet's tree");
                }
            }
            person.setName(trimmed);
            // A save that changes the terms recorded puts the terms in force on the sheet's today on the
            // audit line (blank when none); so does a save from the beginning of time whose terms are not
            // the ones in force on the sheet's today (a later dated entry overrides them).
            boolean termsChanged;
            if (keepTerms) {
                termsChanged = false;
            } else if (termsFrom != null) {
                termsChanged = person.setTermsFrom(termsFrom, terms);
            } else {
                Integer inForce = person.termsOn(sheets.today(sheetId));
                termsChanged = !java.util.Objects.equals(terms, person.getTerms())
                        || !java.util.Objects.equals(terms, inForce);
                person.setTerms(terms);
            }
            // A contact changed from the stored one is recorded on the audit line (blank when cleared).
            String cleanContact = normalContact(contact);
            requireUniqueContact(sheetId, cleanContact, person.getId());
            String contactChange = java.util.Objects.equals(cleanContact, person.getContact()) ? null
                    : "contact=" + (cleanContact != null ? cleanContact : "");
            person.setContact(cleanContact);
            if (!keepTags) {
                person.setTags(ClaimService.cleanTags(tagText));
                recordTags(sheetId, person.getTags());
            }
            // A blank from-date takes the sheet's today, but then a grade left as the row shows it is not recorded.
            LocalDate today = sheets.today(sheetId);
            Integer termsToday = person.termsOn(today);
            String termsChange = termsChanged ? "terms=" + (termsToday != null ? termsToday : "") : null;
            if (gradeFrom != null || !grade.equals(person.gradeOn(today))) {
                // Only a grade the edit records is chosen: a retired one is refused, though a person keeps it.
                grades.requireChoosable(sheetId, grade);
                person.setGradeFrom(gradeFrom != null ? gradeFrom : today, grade);
            }
            // Flushed here so a save that raced another one is refused before it is audited.
            Person saved = people.saveAndFlush(person);
            audit("PERSON_EDITED", sheetId, user, saved, termsChange, contactChange);
            return saved;
        });
    }

    /**
     * Swap the person with the one above ({@code up}) or below them in the list. The top person cannot move
     * up nor the bottom one down. Writes PERSON_MOVED with the person's new position, counting from 1.
     */
    @Transactional
    public Person move(String sheetId, Long id, boolean up, String user) {
        people.lockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        List<Person> all = people.findBySheetIdOrderByPositionAscIdAsc(sheetId);
        int at = -1;
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).getId().equals(id)) {
                at = i;
            }
        }
        int to = up ? at - 1 : at + 1;
        if (at < 0 || to < 0 || to >= all.size()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    up ? "The top person cannot move up" : "The bottom person cannot move down");
        }
        Person person = all.get(at);
        // The list is renumbered 1..n with the two swapped, so ties or gaps never make the swap a no-op.
        for (int i = 0; i < all.size(); i++) {
            long want = i == at ? to + 1L : i == to ? at + 1L : i + 1L;
            if (all.get(i).getPosition() != want) {
                people.setPosition(all.get(i).getId(), want);
            }
        }
        events.publishEvent(new AuditEvent("PERSON_MOVED", sheetId, user.strip(),
                "name=" + person.getName(), "position=" + (to + 1)));
        return people.findByIdAndSheetId(id, sheetId).orElseThrow();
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
     * Unretire a retired person on the sheet's today: they are no longer retired, and the retirement is
     * kept as a past one, from its from-date to today. Anyone not retired is refused. Followed by the
     * rollup lines for the figures it moved.
     */
    @Transactional
    public Person unretire(String sheetId, Long id, String user) {
        return rollup.tracking(sheetId, user, () -> {
            LocalDate on = sheets.today(sheetId);
            Person person = people.findByIdAndSheetId(id, sheetId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
            if (!person.isRetired()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "The person is not retired");
            }
            person.unretire(on);
            Person saved = people.saveAndFlush(person);
            events.publishEvent(new AuditEvent("PERSON_UNRETIRED", sheetId, user.strip(),
                    "name=" + saved.getName(), "on=" + on));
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

    /**
     * Flag the person with a reason until a date (a missing one takes the sheet's today); a blank reason is
     * refused. Only a steward may flag (checked by the caller).
     */
    @Transactional
    public Person flag(String sheetId, Long id, String reason, LocalDate until, String user) {
        sheets.get(sheetId);
        String clean = reason == null ? "" : reason.strip();
        if (clean.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "A flag needs a reason");
        }
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        LocalDate end = until != null ? until : sheets.today(sheetId);
        person.flag(clean, end);
        Person saved = people.saveAndFlush(person);
        events.publishEvent(new AuditEvent("PERSON_FLAGGED", sheetId, user.strip(),
                "name=" + saved.getName(), "reason=" + clean, "until=" + end));
        return saved;
    }

    /**
     * Name the user who may approve or reject the person's PENDING claims as a steward may (blank: none).
     */
    @Transactional
    public Person setApprover(String sheetId, Long id, String approver, String user) {
        sheets.get(sheetId);
        String clean = approver == null ? "" : approver.strip();
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        person.setApprover(clean.isEmpty() ? null : clean);
        Person saved = people.saveAndFlush(person);
        events.publishEvent(new AuditEvent("APPROVER_SET", sheetId, user.strip(),
                "name=" + saved.getName(), "user=" + clean));
        return saved;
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
    private void audit(String event, String sheetId, String user, Person p, String... extras) {
        List<String> fields = new ArrayList<>(List.of("name=" + p.getName(), "grade=" + gradeToday(sheetId, p)));
        for (String extra : extras) {
            if (extra != null) {
                fields.add(extra);
            }
        }
        events.publishEvent(new AuditEvent(event, sheetId, user.strip(), fields.toArray(String[]::new)));
    }

    /** Keeps each of the tags (as stored; null: none) among the tags ever used on the sheet. */
    private void recordTags(String sheetId, String tagList) {
        if (tagList == null) {
            return;
        }
        for (String tag : tagList.split(",")) {
            if (!sheetTags.existsBySheetIdAndName(sheetId, tag)) {
                sheetTags.save(new SheetTag(sheetId, tag));
            }
        }
    }

    /** A contact as stored: trimmed and lower-cased; null when blank or missing. */
    private static String normalContact(String contact) {
        if (contact == null || contact.isBlank()) {
            return null;
        }
        return contact.strip().toLowerCase(java.util.Locale.ROOT);
    }

    /** Refuses a contact already given to another person on the sheet. */
    private void requireUniqueContact(String sheetId, String contact, Long self) {
        if (contact == null) {
            return;
        }
        boolean taken = people.findBySheetIdAndContact(sheetId, contact).stream()
                .anyMatch(p -> !p.getId().equals(self));
        if (taken) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Contact already in use");
        }
    }

    /** Refuses a name already used by another person on the sheet, or as anyone's alias (ignoring case). */
    private void requireUnique(String sheetId, String name, Long self) {
        boolean taken = people.findBySheetIdAndNameIgnoreCase(sheetId, name).stream()
                .anyMatch(p -> !p.getId().equals(self));
        if (taken || !people.findBySheetIdAndAliasIgnoreCase(sheetId, name).isEmpty()
                || usedInTree(sheetId, name, self)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Name already in use");
        }
    }

    /**
     * The other sheets of the sheet's tree: its ancestors, and every descendant of its topmost ancestor
     * (so its own descendants too), among the sheets that exist.
     */
    @Transactional(readOnly = true)
    public List<String> treeSheets(String sheetId) {
        List<String> ancestors = parents.ancestors(sheetId, Integer.MAX_VALUE);
        String root = ancestors.isEmpty() ? sheetId : ancestors.get(ancestors.size() - 1);
        java.util.LinkedHashSet<String> tree = new java.util.LinkedHashSet<>(ancestors);
        tree.add(root);
        tree.addAll(parents.descendants(root));
        tree.addAll(parents.descendants(sheetId));
        tree.remove(sheetId);
        return List.copyOf(tree);
    }

    /**
     * Whether another sheet of the sheet's tree has a person (other than {@code self}) whose name or alias
     * is the given one, ignoring case.
     */
    @Transactional(readOnly = true)
    public boolean usedInTree(String sheetId, String name, Long self) {
        String n = name.strip();
        for (String other : treeSheets(sheetId)) {
            boolean used = java.util.stream.Stream.concat(
                    people.findBySheetIdAndNameIgnoreCase(other, n).stream(),
                    people.findBySheetIdAndAliasIgnoreCase(other, n).stream())
                    .anyMatch(p -> !p.getId().equals(self));
            if (used) {
                return true;
            }
        }
        return false;
    }

    /**
     * The ids of the sheet's people whose name or an alias is also a name or alias on another sheet of
     * the sheet's tree (ignoring case).
     */
    @Transactional(readOnly = true)
    public java.util.Set<Long> clashing(String sheetId) {
        java.util.Set<String> used = new java.util.HashSet<>();
        for (String other : treeSheets(sheetId)) {
            for (Person p : people.findBySheetIdOrderByPositionAscIdAsc(other)) {
                used.add(p.getName().toLowerCase(java.util.Locale.ROOT));
                p.getAliases().forEach(a -> used.add(a.toLowerCase(java.util.Locale.ROOT)));
            }
        }
        java.util.Set<Long> out = new java.util.HashSet<>();
        if (used.isEmpty()) {
            return out;
        }
        for (Person p : people.findBySheetIdOrderByPositionAscIdAsc(sheetId)) {
            boolean clash = used.contains(p.getName().toLowerCase(java.util.Locale.ROOT))
                    || p.getAliases().stream().anyMatch(a -> used.contains(a.toLowerCase(java.util.Locale.ROOT)));
            if (clash) {
                out.add(p.getId());
            }
        }
        return out;
    }

    /**
     * The person on the sheet whose name, else whose alias, is the given one (ignoring case and
     * surrounding spaces).
     */
    @Transactional(readOnly = true)
    public java.util.Optional<Person> findByNameOrAlias(String sheetId, String name) {
        String trimmed = name.strip();
        return people.findBySheetIdAndNameIgnoreCase(sheetId, trimmed).stream().findFirst()
                .or(() -> people.findBySheetIdAndAliasIgnoreCase(sheetId, trimmed).stream().findFirst());
    }

    /**
     * Give the person an alias (stored trimmed). A blank alias, or one equal (ignoring case) to any name
     * or alias on the sheet, is refused.
     */
    @Transactional
    public Person addAlias(String sheetId, Long id, String alias, String user) {
        Person person = people.lockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        String trimmed = alias == null ? "" : alias.strip();
        if (trimmed.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "An alias cannot be blank");
        }
        if (!people.findBySheetIdAndNameIgnoreCase(sheetId, trimmed).isEmpty()
                || !people.findBySheetIdAndAliasIgnoreCase(sheetId, trimmed).isEmpty()
                || usedInTree(sheetId, trimmed, null)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Name already in use");
        }
        person.addAlias(trimmed);
        Person saved = people.saveAndFlush(person);
        events.publishEvent(new AuditEvent("PERSON_ALIAS_ADDED", sheetId, user.strip(),
                "name=" + saved.getName(), "alias=" + trimmed));
        return saved;
    }
}
