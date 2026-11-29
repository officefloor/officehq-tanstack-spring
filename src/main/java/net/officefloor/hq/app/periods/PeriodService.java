package net.officefloor.hq.app.periods;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import net.officefloor.hq.app.claims.Claim;
import net.officefloor.hq.app.claims.ClaimFigures;
import net.officefloor.hq.app.claims.ClaimLogEntry;
import net.officefloor.hq.app.claims.ClaimLogRepository;
import net.officefloor.hq.app.claims.ClaimRepository;
import net.officefloor.hq.app.claims.ClaimStatus;
import net.officefloor.hq.app.people.Person;
import net.officefloor.hq.app.people.PersonRepository;
import net.officefloor.hq.app.settings.SettingService;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class PeriodService {

    private final PeriodRepository periods;
    private final SheetService sheets;
    private final ClaimRepository claims;
    private final PersonRepository people;
    private final ClaimFigures figures;
    private final ApplicationEventPublisher events;
    private final SettingService settings;
    private final ClaimLogRepository log;
    private final net.officefloor.hq.app.people.PersonService personService;
    private final net.officefloor.hq.app.pools.FrozenCuts frozenCuts;
    private final RolloverRecordRepository rollovers;

    public PeriodService(PeriodRepository periods, SheetService sheets, ClaimRepository claims, PersonRepository people,
                         ClaimFigures figures, ApplicationEventPublisher events, SettingService settings,
                         ClaimLogRepository log, @org.springframework.context.annotation.Lazy
                         net.officefloor.hq.app.people.PersonService personService,
                         @org.springframework.context.annotation.Lazy
                         net.officefloor.hq.app.pools.FrozenCuts frozenCuts,
                         RolloverRecordRepository rollovers) {
        this.rollovers = rollovers;
        this.personService = personService;
        this.frozenCuts = frozenCuts;
        this.log = log;
        this.settings = settings;
        this.periods = periods;
        this.sheets = sheets;
        this.claims = claims;
        this.people = people;
        this.figures = figures;
        this.events = events;
    }

    /** The sheet's periods, by from-date. */
    @Transactional(readOnly = true)
    public List<Period> list(String sheetId) {
        return periods.findBySheetIdOrderByFromAsc(sheetId);
    }

    /** Add a period; refused (409, nothing written) when its name is taken on the sheet, its to-date is before
     *  its from-date, or it shares a day with another period of the sheet. A null from-date takes the sheet's today. */
    @Transactional
    public Period add(String sheetId, String user, String name, LocalDate from, LocalDate to) {
        return add(sheetId, user, name, from, to, null);
    }

    /** {@link #add}, with a cap on the OPEN or PENDING claims each person may have in the period (null: none). */
    @Transactional
    public Period add(String sheetId, String user, String name, LocalDate from, LocalDate to, Integer cap) {
        sheets.load(sheetId, user);
        // periods of a sheet are added one at a time, so two overlapping ones cannot both pass the check
        sheets.lock(sheetId);
        LocalDate start = from == null ? sheets.today(sheetId) : from;
        if (to.isBefore(start)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a period cannot end before it starts");
        }
        if (periods.existsBySheetIdAndName(sheetId, name)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a period of that name is already on the sheet");
        }
        if (periods.findBySheetIdOrderByFromAsc(sheetId).stream().anyMatch(p -> p.overlaps(start, to))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the period overlaps another");
        }
        Period saved = periods.saveAndFlush(new Period(sheetId, name, start, to, cap));
        events.publishEvent(PeriodChanged.added(user, saved));
        return saved;
    }

    /** Generate one period per calendar month from {@code from}'s month to {@code to}'s month, each running from the
     *  first to the last day of its month and named yyyy-mm, in order, each audited as PERIOD_ADDED. A month whose name
     *  is already a period of the sheet, or whose days overlap one, is left out. Refused (400, nothing written) when
     *  the to-date is before the from-date. A null from-date takes the sheet's today. Returns how many were made. */
    @Transactional
    public int generate(String sheetId, String user, LocalDate from, LocalDate to) {
        sheets.load(sheetId, user);
        sheets.lock(sheetId);
        // a viewer's press goes through and makes nothing
        if (!settings.roleOf(sheetId, user).mayChange()) return 0;
        LocalDate start = from == null ? sheets.today(sheetId) : from;
        if (to.isBefore(start)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "the to-date is before the from-date");
        }
        List<Period> existing = new java.util.ArrayList<>(periods.findBySheetIdOrderByFromAsc(sheetId));
        int made = 0;
        for (java.time.YearMonth m = java.time.YearMonth.from(start); !m.isAfter(java.time.YearMonth.from(to));
             m = m.plusMonths(1)) {
            String name = m.toString();
            LocalDate first = m.atDay(1);
            LocalDate last = m.atEndOfMonth();
            if (existing.stream().anyMatch(p -> p.getName().equals(name) || p.overlaps(first, last))) continue;
            Period saved = periods.saveAndFlush(new Period(sheetId, name, first, last));
            existing.add(saved);
            events.publishEvent(PeriodChanged.added(user, saved));
            made++;
        }
        return made;
    }

    /** Generate fiscal year {@code year}'s twelve monthly periods — from the first day of the sheet's fiscal start
     *  month in that year — exactly as {@link #generate} does. Returns how many were made. */
    @Transactional
    public int generateFiscalYear(String sheetId, String user, int year) {
        sheets.load(sheetId, user);
        LocalDate first = LocalDate.of(year, settings.fiscalStartMonth(sheetId), 1);
        LocalDate last = java.time.YearMonth.from(first).plusMonths(11).atEndOfMonth();
        return generate(sheetId, user, first, last);
    }

    /** Roll fiscal year {@code year} over (a steward's only): generate the next fiscal year's twelve monthly periods as
     *  {@link #generateFiscalYear} does, then add each person's open figure at the end of the old year's last period —
     *  the figures (as they are now) of their claims belonging (by due-by) to a period of the old year that count at
     *  the end of that last period's day and were then still OPEN or PENDING — to their opening balance for the new
     *  year's first period when this rollover made it, each audited as OPENING_SET (a person with nothing open is left out); then ROLLOVER;
     *  then every old-year period still open is soft-closed as {@link #softClose} would, in start-date order (PERIOD_SOFT_CLOSED).
     *  Refused (nothing written): 403 unless the user is a steward of the sheet, 409 when the old year has no
     *  periods. Returns how many periods were made. */
    @Transactional
    public int rollover(String sheetId, String user, int year) {
        sheets.load(sheetId, user);
        sheets.lock(sheetId);
        if (settings.roleOf(sheetId, user) != net.officefloor.hq.app.settings.Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "only a steward rolls the year over");
        }
        int startMonth = settings.fiscalStartMonth(sheetId);
        LocalDate oldFirst = LocalDate.of(year, startMonth, 1);
        LocalDate newFirst = oldFirst.plusYears(1);
        List<Period> all = periods.findBySheetIdOrderByFromAsc(sheetId);
        List<Period> oldYear = all.stream()
                .filter(p -> !p.getFrom().isBefore(oldFirst) && p.getFrom().isBefore(newFirst)).toList();
        if (oldYear.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the year has no periods");
        }
        LocalDate end = oldYear.stream().map(Period::getTo).max(LocalDate::compareTo).orElseThrow();

        // each person's open figure at the end of the old year, before anything is made
        Map<Long, Person> byId = new java.util.LinkedHashMap<>();
        for (Person person : people.findBySheetIdOrderByPositionAscIdAsc(sheetId)) byId.put(person.getId(), person);
        Map<Long, BigDecimal> open = new java.util.LinkedHashMap<>();
        for (Person person : byId.values()) open.put(person.getId(), BigDecimal.ZERO.setScale(2));
        LocalDate today = sheets.today(sheetId);
        Map<Long, List<ClaimLogEntry>> logs = log.findBySheetIdOrderByIdAsc(sheetId).stream()
                .collect(Collectors.groupingBy(ClaimLogEntry::getClaimId));
        for (Claim c : claims.findBySheetIdOrderByIdDesc(sheetId)) {
            Person person = byId.get(c.getPersonId());
            if (person == null || c.getDueBy() == null) continue;
            if (oldYear.stream().noneMatch(p -> p.contains(c.getDueBy()))) continue;
            List<ClaimLogEntry> entries = logs.get(c.getId());
            ClaimStatus status = ClaimFigures.statusAt(c, entries, end).orElse(null);
            if (status != ClaimStatus.OPEN && status != ClaimStatus.PENDING) continue;
            if (!ClaimFigures.countsAt(person, c, entries, end, today)) continue;
            BigDecimal f = figures.figureOf(sheetId, person, c);
            if (f != null) open.merge(person.getId(), f, BigDecimal::add);
        }

        java.util.Set<Long> before = all.stream().map(Period::getId).collect(Collectors.toSet());
        int made = generateFiscalYear(sheetId, user, year + 1);

        // what an undo takes back: the periods made now and the openings set now
        rollovers.findById(sheetId).ifPresent(r -> {
            rollovers.delete(r);
            rollovers.flush();
        });
        RolloverRecord record = new RolloverRecord(sheetId, user, today, "FY" + year);
        periods.findBySheetIdOrderByFromAsc(sheetId).stream().map(Period::getId)
                .filter(id -> !before.contains(id)).forEach(record.getPeriodIds()::add);

        LocalDate newEnd = newFirst.plusYears(1);
        List<Period> newYear = periods.findBySheetIdOrderByFromAsc(sheetId).stream()
                .filter(p -> !p.getFrom().isBefore(newFirst) && p.getFrom().isBefore(newEnd)).toList();
        Period first = newYear.stream().filter(p -> p.contains(newFirst)).findFirst()
                .orElse(newYear.isEmpty() ? null : newYear.get(0));
        // the open figures are carried only into a first period this rollover made: a year rolled over again carries nothing twice
        if (first != null && record.getPeriodIds().contains(first.getId())) {
            for (Map.Entry<Long, BigDecimal> e : open.entrySet()) {
                BigDecimal amount = e.getValue().setScale(2);
                if (amount.signum() == 0) continue;
                first.addOpening(e.getKey(), amount);
                periods.saveAndFlush(first);
                record.getOpenings().add(new RolloverRecord.Opening(first.getId(), e.getKey(), amount));
                events.publishEvent(PeriodChanged.openingSet(user, first, byId.get(e.getKey()).getName(), amount));
            }
        }
        rollovers.saveAndFlush(record);
        events.publishEvent(PeriodChanged.rolledOver(user, sheetId, "FY" + year, made));

        // then every period of the old year still open is soft-closed, in start-date order, as a soft close would
        for (Period p : periods.findBySheetIdOrderByFromAsc(sheetId)) {
            if (!oldYear.stream().anyMatch(o -> o.getId().equals(p.getId())) || p.isFixed()) continue;
            p.softClose(figuresOf(sheetId, p), carriedOf(sheetId, p));
            Period saved = periods.saveAndFlush(p);
            frozenCuts.freeze(sheetId, saved.getId());
            events.publishEvent(PeriodChanged.softClosed(user, saved));
        }
        return made;
    }

    /** Undo the sheet's last rollover: the periods it generated are removed and the opening balances it set are taken
     *  back; audited as ROLLOVER_UNDONE. Refused (nothing written): 403 unless the user is a steward of the sheet and the
     *  one who made it, 409 when there is no rollover to undo, the sheet's today is not the one it was made on, or a
     *  claim belongs (by due-by, else its date) to a period it generated. */
    @Transactional
    public void undoRollover(String sheetId, String user) {
        sheets.load(sheetId, user);
        sheets.lock(sheetId);
        if (settings.roleOf(sheetId, user) != net.officefloor.hq.app.settings.Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "only a steward undoes a rollover");
        }
        RolloverRecord record = rollovers.findById(sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "there is no rollover to undo"));
        if (!record.getMadeBy().equals(user)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "only the steward who rolled the year over undoes it");
        }
        if (!record.getMadeOn().equals(sheets.today(sheetId))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the rollover was made on another day");
        }
        List<Period> made = periods.findBySheetIdOrderByFromAsc(sheetId).stream()
                .filter(p -> record.getPeriodIds().contains(p.getId())).toList();
        for (Claim c : claims.findBySheetIdOrderByIdDesc(sheetId)) {
            LocalDate home = c.getDueBy() != null ? c.getDueBy() : c.getDate();
            if (home != null && made.stream().anyMatch(p -> p.contains(home))) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "a claim belongs to a period the rollover made");
            }
        }
        for (RolloverRecord.Opening o : record.getOpenings()) {
            if (record.getPeriodIds().contains(o.getPeriodId())) continue;
            periods.findByIdAndSheetId(o.getPeriodId(), sheetId).ifPresent(p -> {
                p.addOpening(o.getPersonId(), o.getAmount().negate());
                if (p.getOpenings().get(o.getPersonId()).signum() == 0) p.getOpenings().remove(o.getPersonId());
                periods.saveAndFlush(p);
            });
        }
        for (Period p : made) {
            frozenCuts.clear(p.getId());
            periods.delete(p);
        }
        periods.flush();
        rollovers.delete(record);
        rollovers.flush();
        events.publishEvent(PeriodChanged.rolloverUndone(user, sheetId, record.getFy()));
    }

    /** Generate calendar year {@code year}'s four quarters, named yyyy-Q1 to yyyy-Q4 and running from the first day of
     *  January, April, July and October to the last day of March, June, September and December, in order, each added
     *  as the period form adds one and audited as PERIOD_ADDED. A quarter whose name is already a period of the sheet,
     *  or whose days overlap one, is left out. Returns how many were made. */
    @Transactional
    public int generateQuarters(String sheetId, String user, int year) {
        sheets.load(sheetId, user);
        sheets.lock(sheetId);
        List<Period> existing = new java.util.ArrayList<>(periods.findBySheetIdOrderByFromAsc(sheetId));
        int made = 0;
        for (int q = 1; q <= 4; q++) {
            String name = year + "-Q" + q;
            LocalDate first = LocalDate.of(year, 3 * q - 2, 1);
            LocalDate last = java.time.YearMonth.of(year, 3 * q).atEndOfMonth();
            if (existing.stream().anyMatch(p -> p.getName().equals(name) || p.overlaps(first, last))) continue;
            Period saved = periods.saveAndFlush(new Period(sheetId, name, first, last));
            existing.add(saved);
            events.publishEvent(PeriodChanged.added(user, saved));
            made++;
        }
        return made;
    }

    /** Close a period, fixing each pool member's cut for it as it stands now, each person's due-total for it now, and its own (their sum): the figures (as they are now)
     *  of the claims due by a date inside it that counted at the end of its last day, by their status log (an n/a figure adding
     *  nothing). Refused (409, nothing written) when it is already closed. */
    @Transactional
    public Period close(String sheetId, String user, long id) {
        sheets.load(sheetId, user);
        // under the sheet row's lock, so no claim of the period changes while its total is fixed
        sheets.lock(sheetId);
        Period period = periods.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such period"));
        // the permission matrix: which roles may close a period
        settings.requireMay(sheetId, user, "close");
        if (period.isClosed()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the period is already closed");
        }
        return fix(sheetId, user, period, false);
    }

    /** Soft-close an open period: its figures are fixed as {@link #close} fixes them, but claims dated inside it can
     *  still be added and changed. Follows the permission matrix's close roles. Refused (409, nothing written) when it
     *  is already closed or soft-closed. */
    @Transactional
    public Period softClose(String sheetId, String user, long id) {
        sheets.load(sheetId, user);
        sheets.lock(sheetId);
        Period period = periods.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such period"));
        settings.requireMay(sheetId, user, "close");
        if (period.isFixed()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the period is already closed");
        }
        period.softClose(figuresOf(sheetId, period), carriedOf(sheetId, period));
        Period saved = periods.saveAndFlush(period);
        frozenCuts.freeze(sheetId, saved.getId());
        events.publishEvent(PeriodChanged.softClosed(user, saved));
        return saved;
    }

    /** Close, as {@link #close} does, every open period whose to-date plus the sheet's grace days is before its today,
     *  in order of their to-dates, each audited with auto=yes. Nothing when the grace days are blank. The close is the
     *  sheet's own (the grace days set it), so it does not follow the permission matrix's close roles; it is done for
     *  any user who may change the sheet — judged on the today being left, when they made the change (a delegation
     *  ending before the new today does not stop it). Runs inside the change of the sheet's today, under the sheet row's lock. */
    @org.springframework.context.event.EventListener
    public void onTodayChanged(net.officefloor.hq.app.sheet.TodayChanged changed) {
        autoClose(changed.sheetId(), changed.user(), changed.from());
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void autoClose(String sheetId, String user, LocalDate changedOn) {
        java.util.Optional<Integer> grace = settings.graceDays(sheetId);
        if (grace.isEmpty()) return;
        sheets.lock(sheetId);
        if (!settings.roleOn(sheetId, user, changedOn).mayChange()) return;
        LocalDate today = sheets.today(sheetId);
        List<Period> due = periods.findBySheetIdOrderByFromAsc(sheetId).stream()
                .filter(p -> !p.isFixed() && p.getTo().plusDays(grace.get()).isBefore(today))
                .sorted(java.util.Comparator.comparing(Period::getTo))
                .toList();
        for (Period period : due) fix(sheetId, user, period, true);
    }

    /** Fix an open (or soft-closed) period's due-totals afresh and close it. */
    private Period fix(String sheetId, String user, Period period, boolean auto) {
        period.close(figuresOf(sheetId, period), carriedOf(sheetId, period));
        Period saved = periods.saveAndFlush(period);
        frozenCuts.freeze(sheetId, saved.getId());
        events.publishEvent(PeriodChanged.closed(user, saved, auto));
        return saved;
    }

    /** Each person's due-total for the period now (by person id). */
    private Map<Long, BigDecimal> figuresOf(String sheetId, Period period) {
        Map<Long, Person> byId = people.findBySheetIdOrderByPositionAscIdAsc(sheetId).stream()
                .collect(Collectors.toMap(Person::getId, Function.identity()));
        Map<Long, BigDecimal> totals = new java.util.LinkedHashMap<>();
        for (Person person : byId.values()) totals.put(person.getId(), BigDecimal.ZERO.setScale(2));
        LocalDate today = sheets.today(sheetId);
        Map<Long, List<ClaimLogEntry>> logs = log.findBySheetIdOrderByIdAsc(sheetId).stream()
                .collect(Collectors.groupingBy(ClaimLogEntry::getClaimId));
        for (Claim c : claims.findBySheetIdOrderByIdDesc(sheetId)) {
            Person person = byId.get(c.getPersonId());
            if (person == null || !period.contains(c.getDueBy())
                    || !ClaimFigures.countsAt(person, c, logs.get(c.getId()), period.getTo(), today)) continue;
            BigDecimal f = figures.figureOf(sheetId, person, c);
            if (f != null) totals.merge(person.getId(), f, BigDecimal::add);
        }
        totals.replaceAll((k, v) -> v.setScale(2));
        return totals;
    }

    /** Each person's carried figure for the period now (by person id): their opening balance for it, and the figures (as they are now) of their claims
     *  belonging (by due-by) to a period of the sheet ending before this one starts, that count at the end of this
     *  period's last day and were then still OPEN or PENDING, by their status log (an n/a figure adding nothing). */
    private Map<Long, BigDecimal> carriedOf(String sheetId, Period period) {
        Map<Long, Person> byId = people.findBySheetIdOrderByPositionAscIdAsc(sheetId).stream()
                .collect(Collectors.toMap(Person::getId, Function.identity()));
        Map<Long, BigDecimal> totals = new java.util.LinkedHashMap<>();
        for (Person person : byId.values()) totals.put(person.getId(), BigDecimal.ZERO.setScale(2));
        LocalDate today = sheets.today(sheetId);
        List<Period> all = periods.findBySheetIdOrderByFromAsc(sheetId);
        Map<Long, List<ClaimLogEntry>> logs = log.findBySheetIdOrderByIdAsc(sheetId).stream()
                .collect(Collectors.groupingBy(ClaimLogEntry::getClaimId));
        // the opening balances pasted for the period
        period.getOpenings().forEach((personId, amount) -> {
            if (byId.containsKey(personId)) totals.merge(personId, amount, BigDecimal::add);
        });
        for (Claim c : claims.findBySheetIdOrderByIdDesc(sheetId)) {
            Person person = byId.get(c.getPersonId());
            if (person == null || c.getDueBy() == null) continue;
            Period home = all.stream().filter(p -> p.contains(c.getDueBy())).findFirst().orElse(null);
            if (home == null || !home.getTo().isBefore(period.getFrom())) continue;
            List<ClaimLogEntry> entries = logs.get(c.getId());
            ClaimStatus status = ClaimFigures.statusAt(c, entries, period.getTo()).orElse(null);
            if (status != ClaimStatus.OPEN && status != ClaimStatus.PENDING) continue;
            if (!ClaimFigures.countsAt(person, c, entries, period.getTo(), today)) continue;
            BigDecimal f = figures.figureOf(sheetId, person, c);
            if (f != null) totals.merge(person.getId(), f, BigDecimal::add);
        }
        totals.replaceAll((k, v) -> v.setScale(2));
        return totals;
    }

    /** The opening balance paste: lines of name,period,amount — a person on the sheet by name or alias (ignoring
     *  case), a period of the sheet by name, an amount of 0.00 or more with up to two decimals; blank lines skipped.
     *  Every line is checked first; any bad line refuses the paste (400, nothing written). Otherwise each line adds its
     *  amount to the person's opening balance for the period, in order, each audited as OPENING_SET. Returns how many
     *  lines went through. */
    @Transactional
    public int importOpenings(String sheetId, String user, String text) {
        sheets.load(sheetId, user);
        sheets.lock(sheetId);
        Map<String, Period> byName = periods.findBySheetIdOrderByFromAsc(sheetId).stream()
                .collect(Collectors.toMap(Period::getName, Function.identity()));
        record Line(Person person, Period period, BigDecimal amount) {}
        List<Line> lines = new java.util.ArrayList<>();
        for (String raw : (text == null ? "" : text).split("\\r?\\n|\\r", -1)) {
            if (raw.isBlank()) continue;
            String[] f = raw.split(",", -1);
            if (f.length != 3) throw badOpening("a line needs a name, a period and an amount");
            String name = f[0].trim();
            if (name.isEmpty()) throw badOpening("a line needs a name");
            Person person = personService.findByNameOrAlias(sheetId, name)
                    .orElseThrow(() -> badOpening("no one of that name on the sheet"));
            Period period = byName.get(f[1].trim());
            if (period == null) throw badOpening("no period of that name on the sheet");
            String amount = f[2].trim();
            if (!OPENING_AMOUNT.matcher(amount).matches()) throw badOpening("not an amount of 0.00 or more");
            lines.add(new Line(person, period, new BigDecimal(amount).setScale(2)));
        }
        if (lines.isEmpty()) throw badOpening("nothing to paste");
        for (Line l : lines) {
            l.period().addOpening(l.person().getId(), l.amount());
            periods.saveAndFlush(l.period());
            events.publishEvent(PeriodChanged.openingSet(user, l.period(), l.person().getName(), l.amount()));
        }
        return lines.size();
    }

    private static final java.util.regex.Pattern OPENING_AMOUNT = java.util.regex.Pattern.compile("\\d{1,10}(\\.\\d{1,2})?");

    private static ResponseStatusException badOpening(String reason) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, reason);
    }

    /** Reopen a closed or soft-closed period, so its due-total is live again. Refused (nothing written): 403 unless
     *  the user is a steward of the sheet, 409 when the period is neither closed nor soft-closed. */
    @Transactional
    public Period reopen(String sheetId, String user, long id) {
        sheets.load(sheetId, user);
        sheets.lock(sheetId);
        Period period = periods.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such period"));
        // the permission matrix: which roles may reopen a period (blank: a steward's only)
        settings.requireMay(sheetId, user, "reopen");
        if (!period.isFixed()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the period is not closed");
        }
        if (period.isLocked()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the period is locked");
        }
        period.reopen();
        Period saved = periods.saveAndFlush(period);
        frozenCuts.clear(saved.getId());
        events.publishEvent(PeriodChanged.reopened(user, saved));
        return saved;
    }

    /** A steward locks ({@code lock}) or unlocks a period; a locked period cannot be reopened. Refused (nothing
     *  written): 403 unless the user is a steward of the sheet, 409 when the period is already locked (or unlocked). */
    @Transactional
    public Period setLocked(String sheetId, String user, long id, boolean lock) {
        sheets.load(sheetId, user);
        sheets.lock(sheetId);
        Period period = periods.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such period"));
        if (settings.roleOf(sheetId, user) != net.officefloor.hq.app.settings.Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "only a steward locks a period");
        }
        if (period.isLocked() == lock) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    lock ? "the period is already locked" : "the period is not locked");
        }
        period.setLocked(lock);
        Period saved = periods.saveAndFlush(period);
        events.publishEvent(lock ? PeriodChanged.locked(user, saved) : PeriodChanged.unlocked(user, saved));
        return saved;
    }

    /** The sheet's period that {@code date} falls in, if any (periods never overlap). */
    @Transactional(readOnly = true)
    public java.util.Optional<Period> containing(String sheetId, LocalDate date) {
        return periods.findBySheetIdOrderByFromAsc(sheetId).stream().filter(p -> p.contains(date)).findFirst();
    }

    /** Refuse (409) opening a claim of {@code personId} due by {@code dueBy} when that falls inside a period with a cap
     *  and the person already has that many OPEN or PENDING claims due by a date inside it. Takes the sheet row's lock
     *  so two openings cannot both pass the check. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void requireUnderCap(String sheetId, long personId, LocalDate dueBy) {
        if (dueBy == null) return;
        sheets.lock(sheetId);
        Period period = containing(sheetId, dueBy).orElse(null);
        if (period == null || period.getCap() == null) return;
        long open = claims.findBySheetIdAndPersonIdOrderByIdAsc(sheetId, personId).stream()
                .filter(c -> c.getStatus().isOpen() && c.getDueBy() != null && period.contains(c.getDueBy()))
                .count();
        if (open >= period.getCap()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "the person already has " + period.getCap() + " open claims in period " + period.getName());
        }
    }

    /** Whether {@code date} falls inside a soft-closed period of the sheet. */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean softClosedOn(String sheetId, LocalDate date) {
        return periods.softClosedOn(sheetId, date);
    }

    /** Refuse (409) a change to a claim due by {@code date} (a claim belongs to the period of its due-by) when that falls inside a closed period of the sheet. Takes
     *  the sheet row's lock so a period cannot close while the change is made. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void requireOpen(String sheetId, LocalDate date) {
        sheets.lock(sheetId);
        if (periods.closedOn(sheetId, date)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the claim is due inside a closed period");
        }
    }
}
