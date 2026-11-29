package net.officefloor.hq.app.people;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import net.officefloor.hq.app.claims.Claim;
import net.officefloor.hq.app.claims.ClaimRepository;
import net.officefloor.hq.app.claims.ClaimService;
import net.officefloor.hq.app.claims.SheetTag;
import net.officefloor.hq.app.pools.PoolMember;
import net.officefloor.hq.app.pools.PoolMemberRepository;
import net.officefloor.hq.app.rollup.Rollup;
import net.officefloor.hq.app.settings.Role;
import net.officefloor.hq.app.settings.SettingService;
import net.officefloor.hq.app.statements.StatementRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class PersonService {

    private final PersonRepository people;
    private final SheetService sheets;
    private final Rollup rollup;
    private final PersonPatronRepository patrons;
    private final PersonWatchRepository watches;
    private final PersonAliasRepository aliases;
    private final ApplicationEventPublisher events;
    private final ClaimRepository claims;
    private final StatementRepository statements;
    private final PoolMemberRepository poolMembers;
    private final SettingService settings;
    private final GradeRetiredRepository retiredGrades;
    private final SheetGradeRepository sheetGrades;
    private final net.officefloor.hq.app.claims.SheetTagRepository sheetTags;
    private final net.officefloor.hq.app.crews.CrewRepository crews;
    private final net.officefloor.hq.app.crews.CrewMemberRepository crewMembers;
    private final net.officefloor.hq.app.periods.PeriodRepository periods;
    private final PersonMergeRepository merges;

    public PersonService(PersonRepository people, PersonPatronRepository patrons, PersonWatchRepository watches,
                         PersonAliasRepository aliases, SheetService sheets, Rollup rollup,
                         ApplicationEventPublisher events, ClaimRepository claims, StatementRepository statements,
                         PoolMemberRepository poolMembers, SettingService settings,
                         net.officefloor.hq.app.claims.SheetTagRepository sheetTags,
                         net.officefloor.hq.app.crews.CrewRepository crews,
                         net.officefloor.hq.app.crews.CrewMemberRepository crewMembers,
                         GradeRetiredRepository retiredGrades, SheetGradeRepository sheetGrades,
                         net.officefloor.hq.app.periods.PeriodRepository periods,
                         PersonMergeRepository merges) {
        this.merges = merges;
        this.periods = periods;
        this.retiredGrades = retiredGrades;
        this.sheetGrades = sheetGrades;
        this.crews = crews;
        this.crewMembers = crewMembers;
        this.sheetTags = sheetTags;
        this.claims = claims;
        this.statements = statements;
        this.poolMembers = poolMembers;
        this.settings = settings;
        this.aliases = aliases;
        this.watches = watches;
        this.people = people;
        this.patrons = patrons;
        this.sheets = sheets;
        this.rollup = rollup;
        this.events = events;
    }

    /** The sheet's people in list order (by their positions). */
    @Transactional(readOnly = true)
    public List<Person> list(String sheetId) {
        return people.findBySheetIdOrderByPositionAscIdAsc(sheetId);
    }

    /** The person on the sheet with this id. */
    @Transactional(readOnly = true)
    public Person findById(String sheetId, long id) {
        return people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
    }

    /** Every alias on the sheet, in the order they were added. */
    @Transactional(readOnly = true)
    public List<PersonAlias> aliases(String sheetId) {
        return aliases.findBySheetIdOrderByIdAsc(sheetId);
    }

    /** The person on the sheet with this name or alias (trimmed), ignoring case. */
    @Transactional(readOnly = true)
    public java.util.Optional<Person> findByNameOrAlias(String sheetId, String name) {
        String trimmed = name.trim();
        return people.findByName(sheetId, trimmed).or(() -> aliases.findByAlias(sheetId, trimmed).stream().findFirst()
                .flatMap(a -> people.findByIdAndSheetId(a.getPersonId(), sheetId)));
    }

    /** Whether any other sheet of the sheet's tree (its ancestors and descendants) has this name as a person's name
     *  or alias, ignoring case. */
    @Transactional(readOnly = true)
    public boolean usedInTree(String sheetId, String name) {
        String trimmed = name.trim();
        for (String other : settings.tree(sheetId)) {
            if (people.nameInUse(other, trimmed, null) || aliases.aliasInUse(other, trimmed)) return true;
        }
        return false;
    }

    /** The ids of the people on the sheet who clash: whose name or an alias is used, as a name or alias, on another
     *  sheet of the sheet's tree (ignoring case). */
    @Transactional(readOnly = true)
    public java.util.Set<Long> clashingIds(String sheetId) {
        java.util.Set<String> used = new java.util.HashSet<>();
        for (String other : settings.tree(sheetId)) {
            people.findBySheetIdOrderByPositionAscIdAsc(other).forEach(p -> used.add(keyOf(p.getName())));
            aliases.findBySheetIdOrderByIdAsc(other).forEach(a -> used.add(keyOf(a.getAlias())));
        }
        java.util.Set<Long> ids = new java.util.HashSet<>();
        if (used.isEmpty()) return ids;
        people.findBySheetIdOrderByPositionAscIdAsc(sheetId).forEach(p -> {
            if (used.contains(keyOf(p.getName()))) ids.add(p.getId());
        });
        aliases.findBySheetIdOrderByIdAsc(sheetId).forEach(a -> {
            if (used.contains(keyOf(a.getAlias()))) ids.add(a.getPersonId());
        });
        return ids;
    }

    private static String keyOf(String name) {
        return name.trim().toLowerCase(java.util.Locale.ROOT);
    }

    /** Give the person an alias (trimmed); refused when blank, or when it equals, ignoring case, any name or alias
     *  on the sheet or on another sheet of its tree. */
    @Transactional
    public Person addAlias(String sheetId, String user, long id, String alias) {
        sheets.load(sheetId, user);
        // aliases are checked across the sheet, not by the store: alias adds there are taken one at a time
        sheets.lock(sheetId);
        Person person = people.lockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        String trimmed = alias == null ? "" : alias.trim();
        if (trimmed.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "alias required");
        }
        if (people.nameInUse(sheetId, trimmed, null) || aliases.aliasInUse(sheetId, trimmed)
                || usedInTree(sheetId, trimmed)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "name already in use");
        }
        aliases.saveAndFlush(new PersonAlias(sheetId, person.getId(), trimmed));
        events.publishEvent(PersonChanged.aliasAdded(user, person, trimmed));
        return person;
    }

    /** Every patron named on the sheet, in the order they were named. */
    @Transactional(readOnly = true)
    public List<PersonPatron> patrons(String sheetId) {
        return patrons.findBySheetIdOrderByIdAsc(sheetId);
    }

    /** The ids of the people on the sheet the user watches. */
    @Transactional(readOnly = true)
    public java.util.Set<Long> watchedIds(String sheetId, String user) {
        return watches.findBySheetIdAndUserName(sheetId, user).stream().map(PersonWatch::getPersonId)
                .collect(java.util.stream.Collectors.toSet());
    }

    /** Start ({@code on}) or stop the user watching the person; a watch already as asked writes nothing. A user who
     *  starts watching again is a watcher from then. */
    @Transactional
    public Person watch(String sheetId, String user, long id, boolean on) {
        sheets.load(sheetId, user);
        Person person = people.lockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        var existing = watches.findByPersonIdAndUserName(person.getId(), user);
        if (on && existing.isEmpty()) {
            watches.saveAndFlush(new PersonWatch(sheetId, person.getId(), user));
            events.publishEvent(PersonChanged.watched(user, person));
        } else if (!on && existing.isPresent()) {
            watches.delete(existing.get());
            watches.flush();
            events.publishEvent(PersonChanged.unwatched(user, person));
        }
        return person;
    }

    /** Name another person on the sheet as the person's patron; refused for the person themselves and for a
     *  patron they have already named. */
    @Transactional
    public Person addPatron(String sheetId, String user, long id, long patronId) {
        sheets.load(sheetId, user);
        Person person = people.lockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        Person patron = people.findByIdAndSheetId(patronId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "no such patron"));
        if (patron.getId().equals(person.getId())) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "a person cannot be their own patron");
        }
        if (patrons.existsByPersonIdAndPatronId(person.getId(), patron.getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "already a patron");
        }
        patrons.saveAndFlush(new PersonPatron(sheetId, person.getId(), patron.getId()));
        events.publishEvent(PersonChanged.patronAdded(user, person, patron));
        return person;
    }

    /** Refused (422, nothing written) when {@code grade} is not one of the sheet's grades or is retired on it. */
    private void refuseRetired(String sheetId, Grade grade) {
        if (grade != null && !GradeService.isGradeOf(sheetGrades, sheetId, grade)) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "no such grade on the sheet");
        }
        if (grade != null && retiredGrades.existsBySheetIdAndGrade(sheetId, grade)) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "that grade is retired");
        }
    }

    /** Add a person to the sheet. */
    @Transactional
    public Person add(String sheetId, String user, String name, Grade grade, String terms, String contact) {
        return add(sheetId, user, name, grade, terms, contact, null);
    }

    /** {@link #add}, with the person's tags: a comma separated text, each tag trimmed and lower-cased, repeats and
     *  blanks dropped (null: none). */
    @Transactional
    public Person add(String sheetId, String user, String name, Grade grade, String terms, String contact,
                      String tags) {
        Integer days = termsOf(terms);
        sheets.load(sheetId, user);
        refuseRetired(sheetId, grade);
        Rollup.Snapshot before = rollup.snapshot(sheetId);
        String trimmed = uniqueName(sheetId, name, null);
        String contactKey = uniqueContact(sheetId, contact, null);
        Person person = new Person(sheetId, trimmed, grade, people.nextPosition(sheetId));
        person.setTerms(days);
        person.setContact(contactKey);
        person.setTags(ClaimService.tagsOf(tags));
        Person saved = people.saveAndFlush(person);
        remember(sheetId, saved.getTags());
        events.publishEvent(PersonChanged.added(user, saved, grade));
        rollup.audit(sheetId, user, before);
        return saved;
    }

    /** Swap the person with the one above ({@code up}) or below them in the list. Refused for the top person moving up
     *  and the bottom person moving down; a refusal writes nothing. The person, at their new place. */
    @Transactional
    public Person move(String sheetId, String user, long id, boolean up) {
        sheets.load(sheetId, user);
        Person person = people.lockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        List<Person> listed = list(sheetId);
        int at = -1;
        for (int i = 0; i < listed.size(); i++) if (listed.get(i).getId().equals(person.getId())) at = i;
        int to = up ? at - 1 : at + 1;
        if (at < 0 || to < 0 || to >= listed.size()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    up ? "already at the top" : "already at the bottom");
        }
        Person other = people.lockByIdAndSheetId(listed.get(to).getId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "the list changed"));
        long mine = person.getPosition();
        long theirs = other.getPosition();
        if (mine == theirs) {
            // a tie (kept in the order added): spread the list out so each person has a place of their own
            for (int i = 0; i < listed.size(); i++) people.placeAt(listed.get(i).getId(), i + 1L);
            mine = at + 1L;
            theirs = to + 1L;
        }
        people.placeAt(person.getId(), theirs);
        people.placeAt(other.getId(), mine);
        events.publishEvent(PersonChanged.moved(user, person, to + 1));
        return people.findByIdAndSheetId(id, sheetId).orElseThrow();
    }

    /** Change a person's name and record their grade from {@code from} (blank: the sheet's today), keeping the grades
     *  already recorded; a grade left as the row showed it (the one in force on the sheet's today) with a blank
     *  from-date records nothing. Refused when the person has been saved since the editor loaded {@code version}. */
    @Transactional
    public Person update(String sheetId, String user, long id, long version, String name, Grade grade, String from,
                         String terms, String contact) {
        return update(sheetId, user, id, version, name, grade, from, terms, contact, null);
    }

    /** {@link #update}, with the person's tags: a null {@code tags} keeps them; otherwise as on {@link #add}. */
    @Transactional
    public Person update(String sheetId, String user, long id, long version, String name, Grade grade, String from,
                         String terms, String contact, String tags) {
        return update(sheetId, user, id, version, name, grade, from, terms, null, contact, tags);
    }

    /** {@link #update}, with the date the terms are recorded from: {@code termsFrom} set records {@code terms} (blank:
     *  none) from that date, keeping those already recorded (replacing any from that same date); blank records them
     *  from the beginning of time, as before, except terms left as the row showed them (those in force on the sheet's
     *  today), which record nothing. */
    @Transactional
    public Person update(String sheetId, String user, long id, long version, String name, Grade grade, String from,
                         String terms, String termsFrom, String contact, String tags) {
        Integer days = termsOf(terms);
        boolean termsDated = termsFrom != null && !termsFrom.isBlank();
        LocalDate termsOn = termsDated ? parseDate(termsFrom) : null;
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        Rollup.Snapshot before = rollup.snapshot(sheetId);
        if (person.getVersion() != version) {
            throw new ResponseStatusException(HttpStatus.PRECONDITION_FAILED, "edited by someone else");
        }
        LocalDate today = sheets.today(sheetId);
        boolean fromBlank = from == null || from.isBlank();
        LocalDate on = fromBlank ? today : parseDate(from);
        person.setName(uniqueName(sheetId, name, id));
        // a person whose alias clashes with another sheet of the tree is refused every edit until it no longer does
        for (PersonAlias a : aliases.findByPersonIdOrderByIdAsc(person.getId())) {
            if (usedInTree(sheetId, a.getAlias())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "an alias clashes on the sheet's tree");
            }
        }
        boolean termsChanged;
        if (termsDated) {
            termsChanged = person.termsFrom(termsOn, days);
        } else if (java.util.Objects.equals(person.termsOn(today), days)) {
            termsChanged = false;
        } else {
            // terms other than those the row showed (in force on the sheet's today) are a change, even when the
            // undated terms already held them
            termsChanged = true;
            person.setTerms(days);
        }
        String contactKey = uniqueContact(sheetId, contact, id);
        boolean contactChanged = !java.util.Objects.equals(person.getContact(), contactKey);
        person.setContact(contactKey);
        if (tags != null) person.setTags(ClaimService.tagsOf(tags));
        if (!(fromBlank && person.gradeOn(today) == grade)) {
            // a person on a retired grade keeps it; it cannot be chosen
            refuseRetired(sheetId, grade);
            person.gradeFrom(on, grade);
        }
        Person saved = people.saveAndFlush(person);
        remember(sheetId, saved.getTags());
        events.publishEvent(PersonChanged.edited(user, saved, saved.gradeOn(today), saved.termsOn(today), termsChanged,
                contactChanged));
        rollup.audit(sheetId, user, before);
        return saved;
    }

    /** The grade on a person's row: give the person {@code grade} from the sheet's today exactly as saving them
     *  through the person form would (their name, terms, contact and tags kept). */
    @Transactional
    public Person inlineGrade(String sheetId, String user, long id, Grade grade) {
        Person p = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        return update(sheetId, user, p.getId(), p.getVersion(), p.getName(), grade, null,
                termsText(p.termsOn(sheets.today(sheetId))), p.getContact());
    }

    /** Give the selected people {@code grade} from {@code from} (blank: the sheet's today), each in list order exactly
     *  as saving them through the person form would (their name and terms kept), in one transaction: a refusal for any
     *  one writes nothing. How many were changed. */
    @Transactional
    public int bulkGrade(String sheetId, String user, java.util.Collection<Long> ids, Grade grade, String from) {
        if (from != null && !from.isBlank()) parseDate(from);
        java.util.Set<Long> selected = java.util.Set.copyOf(ids);
        List<Person> chosen = list(sheetId).stream().filter(p -> selected.contains(p.getId())).toList();
        if (chosen.size() != selected.size()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person");
        }
        for (Person p : chosen) {
            update(sheetId, user, p.getId(), p.getVersion(), p.getName(), grade, from,
                    termsText(p.termsOn(sheets.today(sheetId))), p.getContact());
        }
        return chosen.size();
    }

    /** A grade merge, retroactively: every grade record of each of {@code ids} on {@code from} becomes {@code into}.
     *  Writes no audit line of its own (the merge audits its rollup as a whole). */
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public void regrade(String sheetId, java.util.Collection<Long> ids, Grade from, Grade into) {
        for (Long id : ids) {
            Person person = people.lockByIdAndSheetId(id, sheetId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
            person.regrade(from, into);
            people.saveAndFlush(person);
        }
    }

    /** Retire the selected people from {@code from} (blank: the sheet's today), each in list order exactly as the
     *  row's retire would, in one transaction: a refusal for any one writes nothing. How many were retired. */
    @Transactional
    public int bulkRetire(String sheetId, String user, java.util.Collection<Long> ids, String from) {
        if (from != null && !from.isBlank()) parseDate(from);
        java.util.Set<Long> selected = java.util.Set.copyOf(ids);
        List<Person> chosen = list(sheetId).stream().filter(p -> selected.contains(p.getId())).toList();
        if (chosen.size() != selected.size()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person");
        }
        for (Person p : chosen) retire(sheetId, user, p.getId(), from);
        return chosen.size();
    }

    /** Retire a person from a date (blank: the sheet's today). They count as retired at once, whatever the date;
     *  from the day the date is reached their OPEN and PENDING claims count in no live total. */
    @Transactional
    public Person retire(String sheetId, String user, long id, String from) {
        sheets.load(sheetId, user);
        Person person = people.lockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        LocalDate on = from == null || from.isBlank() ? sheets.today(sheetId) : parseDate(from);
        Rollup.Snapshot before = rollup.snapshot(sheetId);
        person.setRetiredFrom(on);
        Person saved = people.saveAndFlush(person);
        events.publishEvent(PersonChanged.retired(user, saved));
        // a retirement date already reached takes their OPEN and PENDING claims out of the live totals
        rollup.audit(sheetId, user, before);
        return saved;
    }

    /** Unretire a retired person on the sheet's today: they are no longer retired, and the retirement is kept as a
     *  past one from its from-date to today. Refused (409, nothing written) for anyone not retired. */
    @Transactional
    public Person unretire(String sheetId, String user, long id) {
        sheets.load(sheetId, user);
        Person person = people.lockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        if (!person.isRetired()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the person is not retired");
        }
        LocalDate on = sheets.today(sheetId);
        Rollup.Snapshot before = rollup.snapshot(sheetId);
        person.unretire(on);
        Person saved = people.saveAndFlush(person);
        events.publishEvent(PersonChanged.unretired(user, saved, on));
        // their OPEN and PENDING claims count in the live totals again
        rollup.audit(sheetId, user, before);
        return saved;
    }

    /** Hold the selected people from {@code from} (blank: the sheet's today) to {@code to} (blank: open-ended), each in
     *  list order exactly as the row's hold would, in one transaction: a refusal for any one writes nothing. How many
     *  were held. */
    @Transactional
    public int bulkHold(String sheetId, String user, java.util.Collection<Long> ids, String from, String to) {
        LocalDate start = from == null || from.isBlank() ? sheets.today(sheetId) : parseDate(from);
        LocalDate end = to == null || to.isBlank() ? null : parseDate(to);
        if (end != null && end.isBefore(start)) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "to-date before from-date");
        }
        java.util.Set<Long> selected = java.util.Set.copyOf(ids);
        List<Person> chosen = list(sheetId).stream().filter(p -> selected.contains(p.getId())).toList();
        if (chosen.size() != selected.size()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person");
        }
        for (Person p : chosen) hold(sheetId, user, p.getId(), from, to);
        return chosen.size();
    }

    /** Add a hold on a person from {@code from} (blank: the sheet's today) to {@code to} (blank: open-ended): while it is
     *  in force they get no pool cut (their claims still count in every total). Refused when the to-date is before the from-date. */
    @Transactional
    public Person hold(String sheetId, String user, long id, String from, String to) {
        sheets.load(sheetId, user);
        Person person = people.lockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        LocalDate start = from == null || from.isBlank() ? sheets.today(sheetId) : parseDate(from);
        LocalDate end = to == null || to.isBlank() ? null : parseDate(to);
        if (end != null && end.isBefore(start)) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "to-date before from-date");
        }
        Rollup.Snapshot before = rollup.snapshot(sheetId);
        person.hold(start, end);
        Person saved = people.saveAndFlush(person);
        events.publishEvent(PersonChanged.held(user, saved, start));
        rollup.audit(sheetId, user, before);
        return saved;
    }

    /** Name {@code approver} (trimmed; blank: none) the person's approver: that user may approve or reject the
     *  person's PENDING claims as a steward may. Refused (400, nothing written) when the name holds whitespace. */
    @Transactional
    public Person setApprover(String sheetId, String user, long id, String approver) {
        sheets.load(sheetId, user);
        Person person = people.lockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        String name = approver == null ? "" : approver.trim();
        if (name.chars().anyMatch(Character::isWhitespace)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "an approver is one user name");
        }
        person.setApprover(name.isEmpty() ? null : name);
        Person saved = people.saveAndFlush(person);
        events.publishEvent(PersonChanged.approverSet(user, saved));
        return saved;
    }

    /** A steward flags a person with {@code reason} (trimmed) until {@code until}, replacing any earlier flag: while
     *  the sheet's today is on or before it, only a steward may open their claims. Refused (403, nothing written) when
     *  the user is not a steward; (400) when the reason is blank or the date is not a real date. */
    @Transactional
    public Person flag(String sheetId, String user, long id, String reason, String until) {
        sheets.load(sheetId, user);
        if (settings.roleOf(sheetId, user) != Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "only a steward flags a person");
        }
        Person person = people.lockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        String trimmed = reason == null ? "" : reason.trim();
        if (trimmed.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "reason required");
        }
        if (until == null || until.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "until date required");
        }
        LocalDate end = parseDate(until);
        person.flag(trimmed, end);
        Person saved = people.saveAndFlush(person);
        events.publishEvent(PersonChanged.flagged(user, saved, trimmed, end));
        return saved;
    }

    /** Move {@code from}'s figure in {@code figures} to {@code into}, added to any figure {@code into} has there. */
    private static void foldInto(java.util.Map<Long, java.math.BigDecimal> figures, long from, long into) {
        java.math.BigDecimal moved = figures.remove(from);
        if (moved != null) figures.merge(into, moved, (a, b) -> a.add(b).setScale(2));
    }

    /**
     * A steward merges a person into another on the sheet. The merged person's claims move to the other (numbers and
     * dates kept), listed after the other's claims in the order they were added, each keeping any figure a statement
     * bound; the merged name and aliases become the other's aliases; the merged person's patrons are added to the
     * other's (not the other themselves, no repeats), and anyone naming the merged person as patron names the other
     * instead (no repeats); their pool memberships move to the other (shares added where the other is already a
     * member); the crews they lead are led by the other, and their crew memberships move to the other (dropped where
     * the other already leads or is in the crew); the figures fixed for them in closed periods, and their opening
     * balances, are added to the other's. Their statements become the other's, listed before the other's own (the other's last statement stays
     * theirs, or, having none, becomes the merged person's); their holds, watchers and contact are dropped, and they
     * leave the sheet. Refused (403,
     * nothing written) when the user is not a steward; (409) for the same person, or when either is retired.
     */
    @Transactional
    public Person merge(String sheetId, String user, long id, long intoId) {
        sheets.load(sheetId, user);
        if (settings.roleOf(sheetId, user) != Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "only a steward merges people");
        }
        if (id == intoId) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a person cannot be merged into themselves");
        }
        // locked in id order, so two merges of the same pair cannot deadlock
        Person first = people.lockByIdAndSheetId(Math.min(id, intoId), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        Person second = people.lockByIdAndSheetId(Math.max(id, intoId), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        Person from = first.getId() == id ? first : second;
        Person into = first.getId() == id ? second : first;
        if (from.isRetired() || into.isRetired()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a retired person cannot be merged");
        }
        Rollup.Snapshot before = rollup.snapshot(sheetId);

        // claims: added to the other's list after their own, in the order they were added; bound figures kept
        List<Claim> moved = claims.findBySheetIdAndPersonIdOrderByIdAsc(sheetId, from.getId());
        for (Claim c : moved) c.mergeInto(into.getId(), claims.nextListed());
        claims.saveAllAndFlush(moved);

        // aliases: the merged name, then the merged aliases
        List<PersonAlias> oldAliases = aliases.findByPersonIdOrderByIdAsc(from.getId());
        aliases.deleteAll(oldAliases);
        aliases.flush();

        // patrons: worked out before the merged person's rows go
        List<PersonPatron> all = patrons.findBySheetIdOrderByIdAsc(sheetId);
        java.util.Set<List<Long>> kept = new java.util.HashSet<>();
        for (PersonPatron pp : all) {
            if (!pp.getPersonId().equals(from.getId()) && !pp.getPatronId().equals(from.getId())) {
                kept.add(List.of(pp.getPersonId(), pp.getPatronId()));
            }
        }
        java.util.LinkedHashSet<List<Long>> added = new java.util.LinkedHashSet<>();
        for (PersonPatron pp : all) {
            Long person = pp.getPersonId().equals(from.getId()) ? into.getId() : pp.getPersonId();
            Long patron = pp.getPatronId().equals(from.getId()) ? into.getId() : pp.getPatronId();
            if (person.equals(pp.getPersonId()) && patron.equals(pp.getPatronId())) continue;
            List<Long> pair = List.of(person, patron);
            if (!person.equals(patron) && !kept.contains(pair)) added.add(pair);
        }
        patrons.deleteAll(all.stream().filter(pp -> pp.getPersonId().equals(from.getId())
                || pp.getPatronId().equals(from.getId())).toList());
        patrons.flush();

        // pool memberships: moved, or the share added to the other's
        for (PoolMember m : poolMembers.findByPersonIdOrderByIdAsc(from.getId())) {
            var theirs = poolMembers.findByPoolIdAndPersonId(m.getPoolId(), into.getId());
            if (theirs.isPresent()) {
                theirs.get().setShare(theirs.get().getShare().add(m.getShare()));
                poolMembers.save(theirs.get());
                poolMembers.delete(m);
            } else {
                m.setPersonId(into.getId());
                poolMembers.save(m);
            }
            poolMembers.flush();
        }

        // crews: the merged person's leads and memberships go to the other (no repeats, never a member of their own crew)
        java.util.Map<Long, net.officefloor.hq.app.crews.Crew> crewById = new java.util.HashMap<>();
        for (net.officefloor.hq.app.crews.Crew c : crews.findBySheetIdOrderByIdAsc(sheetId)) {
            crewById.put(c.getId(), c);
            if (c.getLeadId().equals(from.getId())) {
                c.setLeadId(into.getId());
                crews.save(c);
            }
        }
        crews.flush();
        java.util.Set<Long> inCrew = new java.util.HashSet<>();
        for (net.officefloor.hq.app.crews.CrewMember m : crewMembers.findBySheetIdOrderByIdAsc(sheetId)) {
            if (m.getPersonId().equals(into.getId())) inCrew.add(m.getCrewId());
        }
        for (net.officefloor.hq.app.crews.CrewMember m : crewMembers.findBySheetIdOrderByIdAsc(sheetId)) {
            boolean intoLeads = crewById.get(m.getCrewId()) != null
                    && crewById.get(m.getCrewId()).getLeadId().equals(into.getId());
            if (m.getPersonId().equals(into.getId())) {
                if (intoLeads) crewMembers.delete(m);
            } else if (m.getPersonId().equals(from.getId())) {
                if (intoLeads || !inCrew.add(m.getCrewId())) {
                    crewMembers.delete(m);
                } else {
                    m.setPersonId(into.getId());
                    crewMembers.save(m);
                }
            }
        }
        crewMembers.flush();

        // periods: the figures fixed for the merged person when a period was closed (and their opening balances) are
        // added to the other's, so a closed period's figures still add up to its total
        for (net.officefloor.hq.app.periods.Period p : periods.findBySheetIdOrderByFromAsc(sheetId)) {
            foldInto(p.getClosedFigures(), from.getId(), into.getId());
            foldInto(p.getClosedCarried(), from.getId(), into.getId());
            foldInto(p.getOpenings(), from.getId(), into.getId());
            periods.save(p);
        }
        periods.flush();

        // statements handed to the other, before their own; watchers dropped; holds, grades and contact go with the person
        statements.handOver(sheetId, from.getId(), sheetId, into.getId());
        watches.deleteAll(watches.findBySheetIdAndPersonIdOrderByIdAsc(sheetId, from.getId()));
        watches.flush();
        statements.dropAway(from.getId(), null);
        // the merged person is parked (on no sheet's list), so the merge can be undone; their holds and contact go
        String fromName = from.getName();
        sheets.load(PersonMerge.PARKED_SHEET, user);
        from.park();
        people.saveAndFlush(from);

        List<Long> aliasIds = new java.util.ArrayList<>();
        aliasIds.add(aliases.saveAndFlush(new PersonAlias(sheetId, into.getId(), fromName)).getId());
        for (PersonAlias a : oldAliases) {
            aliasIds.add(aliases.saveAndFlush(new PersonAlias(sheetId, into.getId(), a.getAlias())).getId());
        }
        merges.saveAndFlush(new PersonMerge(sheetId, into.getId(), from.getId(), fromName, user, sheets.today(sheetId),
                moved.stream().map(Claim::getId).toList(), aliasIds,
                oldAliases.stream().map(PersonAlias::getAlias).toList()));
        for (List<Long> pair : added) {
            patrons.saveAndFlush(new PersonPatron(sheetId, pair.get(0), pair.get(1)));
        }

        events.publishEvent(PersonChanged.merged(user, fromName, into));
        rollup.audit(sheetId, user, before);
        return into;
    }

    /**
     * Undo the last merge into the person: only the steward who made it, on the same sheet-today it was made. The
     * merged person is back at the end of the list, as they were (grades, terms, tags, flag, approver), with the claims
     * that came from them still on the sheet (their numbers, status and figures as they are now) and their own aliases,
     * which leave the other's together with the merged name. Patron, pool, crew, period and statement changes stay.
     * Refused (403, nothing written) for anyone but the steward who made the merge; (409) for a person with no merge to
     * undo, any later day, or a name of theirs since taken on the sheet.
     */
    @Transactional
    public Person undoMerge(String sheetId, String user, long id) {
        sheets.load(sheetId, user);
        if (settings.roleOf(sheetId, user) != Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "only a steward undoes a merge");
        }
        Person into = people.lockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        PersonMerge merge = merges.findFirstBySheetIdAndIntoIdOrderByIdDesc(sheetId, into.getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "no merge to undo"));
        if (!merge.getByUser().equals(user)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "only the steward who made the merge undoes it");
        }
        if (!merge.getOnDate().equals(sheets.today(sheetId))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a merge is undone only on the day it was made");
        }
        Person from = people.lockByIdAndSheetId(merge.getFromId(), PersonMerge.PARKED_SHEET)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "the merged person is gone"));
        Rollup.Snapshot before = rollup.snapshot(sheetId);

        // the names the merge gave the other leave them
        List<Long> given = merge.getAliasIds();
        aliases.deleteAll(aliases.findByPersonIdOrderByIdAsc(into.getId()).stream()
                .filter(a -> given.contains(a.getId())).toList());
        aliases.flush();
        // their name and aliases must still be free on the sheet (the whole undo is rolled back otherwise)
        List<String> names = new java.util.ArrayList<>();
        names.add(merge.getFromName());
        names.addAll(merge.getAliases());
        for (String n : names) {
            if (people.nameInUse(sheetId, n, null) || aliases.aliasInUse(sheetId, n)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "a name of theirs is taken on the sheet");
            }
        }

        // the person, back at the end of the list, with their own aliases
        from.unpark(sheetId, merge.getFromName(), people.nextPosition(sheetId));
        Person restored = people.saveAndFlush(from);
        for (String a : merge.getAliases()) aliases.saveAndFlush(new PersonAlias(sheetId, restored.getId(), a));

        // the claims that came from them and are still the other's, as they are now
        List<Claim> back = claims.findAllById(merge.getClaimIds()).stream()
                .filter(c -> sheetId.equals(c.getSheetId()) && into.getId().equals(c.getPersonId()))
                .toList();
        for (Claim c : back) c.unmergeTo(restored.getId());
        claims.saveAllAndFlush(back);

        merges.delete(merge);
        merges.flush();

        events.publishEvent(PersonChanged.mergeUndone(user, restored, into));
        rollup.audit(sheetId, user, before);
        return restored;
    }

    /** Terms as the person form shows them: blank for none. */
    static String termsText(Integer days) { return days == null ? null : String.valueOf(days); }

    /** A person's own terms: a whole number of days, or blank for none. */
    private static Integer termsOf(String text) {
        if (text == null || text.isBlank()) return null;
        if (!text.trim().matches("\\d{1,4}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "the terms are a number of days");
        }
        return Integer.valueOf(text.trim());
    }

    private static LocalDate parseDate(String text) {
        try {
            return LocalDate.parse(text.trim());
        } catch (DateTimeParseException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "not a date");
        }
    }

    /** The contact without surrounding spaces and lower-cased (blank: none); refused when another person on the
     *  sheet has it. */
    private String uniqueContact(String sheetId, String contact, Long exceptId) {
        if (contact == null || contact.isBlank()) return null;
        String key = contact.trim().toLowerCase(java.util.Locale.ROOT);
        if (people.contactInUse(sheetId, key, exceptId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "contact already in use");
        }
        return key;
    }

    /** The name without surrounding spaces; refused when another person on the sheet has it, or anyone on the sheet
     *  has it as an alias, or any other sheet of its tree has it as a name or alias, ignoring case. */
    private String uniqueName(String sheetId, String name, Long exceptId) {
        String trimmed = name.trim();
        if (people.nameInUse(sheetId, trimmed, exceptId) || aliases.aliasInUse(sheetId, trimmed)
                || usedInTree(sheetId, trimmed)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "name already in use");
        }
        return trimmed;
    }

    /** Keep {@code tags} among those used on the sheet. */
    private void remember(String sheetId, List<String> tags) {
        for (String t : tags) {
            if (!sheetTags.existsBySheetIdAndTag(sheetId, t)) sheetTags.saveAndFlush(new SheetTag(sheetId, t));
        }
    }
}
