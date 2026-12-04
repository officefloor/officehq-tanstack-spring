package net.officefloor.hq.app.periods;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.access.AccessService;
import net.officefloor.hq.app.access.Role;
import net.officefloor.hq.app.claims.Claim;
import net.officefloor.hq.app.claims.ClaimLogEntry;
import net.officefloor.hq.app.claims.ClaimLogRepository;
import net.officefloor.hq.app.claims.ClaimRepository;
import net.officefloor.hq.app.claims.ClaimStatus;
import net.officefloor.hq.app.claims.Dues;
import net.officefloor.hq.app.people.Person;
import net.officefloor.hq.app.people.PersonRepository;
import net.officefloor.hq.app.pools.PoolCutFreezer;
import net.officefloor.hq.app.sheet.SheetService;
import net.officefloor.hq.app.sheet.SheetSettings;
import net.officefloor.hq.app.sheet.TodayListener;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * The sheet's periods. A period's name is unique on the sheet (409 otherwise), its from-date is on
 * or before its to-date (400 otherwise), and it overlaps no other period on the sheet (409).
 */
@Service
public class PeriodService implements TodayListener {

    private final PeriodRepository periods;
    private final SheetService sheets;
    private final Audit audit;
    private final ClaimRepository claims;
    private final PersonRepository people;
    private final Dues dues;
    private final AccessService access;
    private final PeriodPersonTotalRepository personTotals;
    private final ClaimLogRepository log;
    private final SheetSettings settings;
    private final OpeningBalanceRepository openings;
    private final PoolCutFreezer poolCuts;
    private final RolloverRepository rollovers;

    public PeriodService(PeriodRepository periods, SheetService sheets, Audit audit,
            ClaimRepository claims, PersonRepository people, Dues dues, AccessService access,
            PeriodPersonTotalRepository personTotals, ClaimLogRepository log, SheetSettings settings,
            OpeningBalanceRepository openings, PoolCutFreezer poolCuts, RolloverRepository rollovers) {
        this.rollovers = rollovers;
        this.poolCuts = poolCuts;
        this.openings = openings;
        this.settings = settings;
        this.log = log;
        this.access = access;
        this.personTotals = personTotals;
        this.periods = periods;
        this.sheets = sheets;
        this.audit = audit;
        this.claims = claims;
        this.people = people;
        this.dues = dues;
    }

    @Transactional(readOnly = true)
    public List<Period> list(String sheetId) {
        return periods.findBySheetIdOrderByFromAsc(sheetId);
    }

    /** The sheet's periods as the screen sees them, each closed one with its people's fixed figures. */
    @Transactional(readOnly = true)
    public List<PeriodView> views(String sheetId) {
        List<Period> all = periods.findBySheetIdOrderByFromAsc(sheetId);
        List<PeriodPersonTotal> fixed = personTotals.findByPeriodIdIn(
                all.stream().filter(Period::isFixed).map(Period::getId).toList());
        int start = settings.fiscalStartMonth(sheetId);
        List<OpeningBalance> opening = openings.findBySheetId(sheetId);
        List<Claim> sheetClaims = claims.findBySheetIdOrderByIdDesc(sheetId);
        return all.stream().map(p -> PeriodView.of(p, fixed, start, opening, sheetClaims)).toList();
    }

    /** The period as the screen sees it, with its people's fixed figures when closed. */
    @Transactional(readOnly = true)
    public PeriodView view(Period period) {
        return PeriodView.of(period, period.isFixed()
                ? personTotals.findByPeriodIdIn(List.of(period.getId())) : List.of(),
                settings.fiscalStartMonth(period.getSheetId()), openings.findByPeriodId(period.getId()),
                claims.findBySheetIdOrderByIdDesc(period.getSheetId()));
    }

    @Transactional
    public Period add(String sheetId, String user, String name, String fromDate, String toDate, String capText) {
        String trimmed = name.strip();
        Integer cap = capOf(capText);
        LocalDate from = fromDate == null || fromDate.isBlank() ? sheets.today(sheetId) : dateOf(fromDate);
        LocalDate to = dateOf(toDate);
        if (from.isAfter(to)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "from-date after to-date");
        }
        // the sheet stays locked until this transaction ends, so two periods added at once are
        // checked one after the other and never overlap
        sheets.lock(sheetId);
        for (Period other : periods.findBySheetIdOrderByFromAsc(sheetId)) {
            if (other.getName().equals(trimmed)) {
                throw nameInUse();
            }
            if (other.overlaps(from, to)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "overlaps period " + other.getName());
            }
        }
        Period added;
        try {
            added = periods.saveAndFlush(new Period(sheetId, trimmed, from, to, cap));
        } catch (DataIntegrityViolationException raced) {
            throw nameInUse();
        }
        audit.recordOnCommit("PERIOD_ADDED sheet=" + sheetId + " by=" + user + " period=" + added.getName()
                + " from=" + added.getFrom() + " to=" + added.getTo()
                + (added.getCap() == null ? "" : " cap=" + added.getCap()));
        return added;
    }

    /**
     * Make one period per calendar month from the from-date's month to the to-date's month, each
     * from the first to the last day of its month and named yyyy-mm. A month whose name is already
     * a period, or whose days overlap a period on the sheet, is left out. A to-date before the
     * from-date is refused (400). Returns how many were made.
     */
    @Transactional
    public int generate(String sheetId, String user, String fromDate, String toDate) {
        LocalDate from = fromDate == null || fromDate.isBlank() ? sheets.today(sheetId) : dateOf(fromDate);
        if (toDate == null || toDate.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "to-date required");
        }
        LocalDate to = dateOf(toDate);
        if (to.isBefore(from)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "to-date before from-date");
        }
        return generateMonths(sheetId, user, from, to);
    }

    /**
     * Make the twelve monthly periods of the fiscal year FY&lt;year&gt; (from the sheet's fiscal start
     * month of that year), exactly as {@link #generate} makes them. A year that is not a whole
     * year of four digits is refused (400). Returns how many were made.
     */
    @Transactional
    public int generateFiscalYear(String sheetId, String user, String yearText) {
        int year = yearOf(yearText);
        LocalDate from = LocalDate.of(year, settings.fiscalStartMonth(sheetId), 1);
        LocalDate to = from.plusMonths(11);
        return generateMonths(sheetId, user, from, to);
    }

    /**
     * Roll the fiscal year FY&lt;year&gt; over, by a steward only (403 otherwise): the next fiscal
     * year's twelve periods are made exactly as {@link #generateFiscalYear} makes them, then each
     * person's open figure at the end of the old year's last period (the due of their claims that
     * count, due inside a period of the old year, OPEN or PENDING at that period's end) is added to
     * their carried figure for the new year's first period as an opening balance (OPENING_SET), and
     * ROLLOVER is written; then every period of the old year still open is soft-closed, in start-date
     * order, as {@link #softClose} would (PERIOD_SOFT_CLOSED). A year already rolled over (and not undone) carries no opening balances
     * again. The rollover is recorded, with the periods it generated and the opening balances it
     * set, so the last one can be undone ({@link #undoRollover}). A year that is not yyyy is 400; a
     * year with no periods 409. Returns how many periods were made.
     */
    @Transactional
    public int rollover(String sheetId, String user, String yearText) {
        int year = yearOf(yearText);
        access.refuseUnlessSteward(sheetId, user, "roll the year over");
        sheets.lock(sheetId);
        int start = settings.fiscalStartMonth(sheetId);
        List<Period> old = periods.findBySheetIdOrderByFromAsc(sheetId).stream()
                .filter(p -> SheetSettings.fiscalYearOf(p.getFrom(), start) == year)
                .toList();
        if (old.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "no periods in FY" + year);
        }
        Period last = old.stream().max(Comparator.comparing(Period::getTo)).orElseThrow();
        LocalDate today = sheets.today(sheetId);
        Map<Long, List<ClaimLogEntry>> logs = log.findBySheetIdOrderByIdAsc(sheetId).stream()
                .collect(Collectors.groupingBy(ClaimLogEntry::getClaimId));
        List<Person> everyone = people.findBySheetIdOrderByPositionAscIdAsc(sheetId);
        Map<Long, Person> persons = new HashMap<>();
        everyone.forEach(p -> persons.put(p.getId(), p));
        Map<Long, BigDecimal> open = new HashMap<>();
        for (Claim claim : claims.findBySheetIdOrderByIdDesc(sheetId)) {
            if (claim.getDueBy() == null || old.stream().noneMatch(q -> q.contains(claim.getDueBy()))) {
                continue;
            }
            Person person = persons.get(claim.getPersonId());
            ClaimStatus atEnd = ClaimLogEntry.statusAt(logs.get(claim.getId()), last.getTo(), claim.getStatus());
            if (person == null || atEnd == null || !atEnd.isOpen() || !claim.countsAtEnd(atEnd, person, today)) {
                continue;
            }
            BigDecimal figure = dues.shown(sheetId, person, claim, today);
            if (figure != null) {
                open.merge(person.getId(), figure, BigDecimal::add);
            }
        }
        // a year already rolled over (and not undone) has had its open figures carried once
        boolean carried = rollovers.existsBySheetIdAndFyAndUndoneFalse(sheetId, year);
        Rollover rollover = rollovers.saveAndFlush(new Rollover(sheetId, user, today, year));
        java.util.Set<Long> before = periods.findBySheetIdOrderByFromAsc(sheetId).stream()
                .map(Period::getId).collect(Collectors.toSet());
        int made = generateFiscalYear(sheetId, user, Integer.toString(year + 1));
        for (Period generated : periods.findBySheetIdOrderByFromAsc(sheetId)) {
            if (!before.contains(generated.getId())) {
                generated.setRolloverId(rollover.getId());
            }
        }
        periods.flush();
        Period first = periods.findBySheetIdOrderByFromAsc(sheetId).stream()
                .filter(p -> SheetSettings.fiscalYearOf(p.getFrom(), start) == year + 1)
                .findFirst().orElse(null);
        if (first != null && !carried) {
            for (Person person : everyone) {
                BigDecimal amount = open.get(person.getId());
                if (amount == null || amount.signum() == 0) {
                    continue;
                }
                amount = amount.setScale(2, java.math.RoundingMode.HALF_UP);
                OpeningBalance set = new OpeningBalance(sheetId, first.getId(), person.getId(), amount);
                set.setRolloverId(rollover.getId());
                openings.save(set);
                audit.recordOnCommit("OPENING_SET sheet=" + sheetId + " by=" + user + " name=" + person.getName()
                        + " period=" + first.getName() + " amount=" + amount.toPlainString());
            }
            openings.flush();
        }
        audit.recordOnCommit("ROLLOVER sheet=" + sheetId + " by=" + user + " fy=FY" + year + " periods=" + made);
        // every period of the old year still open is soft-closed, in start-date order
        for (Period period : old) {
            Period current = periods.findById(period.getId()).orElse(null);
            if (current != null && !current.isFixed()) {
                fix(sheetId, user, current, false, true);
            }
        }
        return made;
    }

    /**
     * Undo the sheet's last rollover, by the steward who made it (403 otherwise) on the sheet-today
     * it was made (409 otherwise): the periods it generated are removed and the opening balances it
     * set are taken back, and ROLLOVER_UNDONE is written. No rollover to undo (none made, or the
     * last already undone) is 409, as is a generated period that a claim's date now falls in.
     */
    @Transactional
    public void undoRollover(String sheetId, String user) {
        access.refuseUnlessSteward(sheetId, user, "undo a rollover");
        sheets.lock(sheetId);
        Rollover last = rollovers.findFirstBySheetIdOrderByIdDesc(sheetId)
                .filter(r -> !r.isUndone())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "no rollover to undo"));
        if (!last.getMadeBy().equals(user)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "only " + last.getMadeBy() + ", who made the rollover, may undo it");
        }
        if (!last.getMadeOn().equals(sheets.today(sheetId))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "the rollover can only be undone on " + last.getMadeOn());
        }
        List<Period> generated = periods.findByRolloverId(last.getId());
        for (Claim claim : claims.findBySheetIdOrderByIdDesc(sheetId)) {
            for (Period period : generated) {
                if (claim.getDate() != null && period.contains(claim.getDate())) {
                    throw new ResponseStatusException(HttpStatus.CONFLICT,
                            "a claim now belongs to period " + period.getName());
                }
            }
        }
        openings.deleteAll(openings.findByRolloverId(last.getId()));
        openings.flush();
        for (Period period : generated) {
            openings.deleteAll(openings.findByPeriodId(period.getId()));
            openings.flush();
            personTotals.deleteByPeriod(period.getId());
            poolCuts.release(period.getId());
            periods.delete(period);
        }
        periods.flush();
        last.markUndone();
        rollovers.flush();
        audit.recordOnCommit("ROLLOVER_UNDONE sheet=" + sheetId + " by=" + user + " fy=FY" + last.getFy());
    }

    /**
     * Make the four calendar quarters of the year, named &lt;yyyy&gt;-Q1 to &lt;yyyy&gt;-Q4, each from the
     * first day of its first month to the last day of its third. A quarter whose name is already a
     * period, or whose days overlap a period on the sheet, is left out. A year that is not a whole
     * year of four digits is refused (400). Returns how many were made.
     */
    @Transactional
    public int generateQuarters(String sheetId, String user, String yearText) {
        int year = yearOf(yearText);
        List<Range> quarters = new ArrayList<>();
        for (int q = 1; q <= 4; q++) {
            YearMonth first = YearMonth.of(year, q * 3 - 2);
            quarters.add(new Range(year + "-Q" + q, first.atDay(1), first.plusMonths(2).atEndOfMonth()));
        }
        return generateRanges(sheetId, user, quarters);
    }

    private int generateMonths(String sheetId, String user, LocalDate from, LocalDate to) {
        List<Range> months = new ArrayList<>();
        for (YearMonth month = YearMonth.from(from); !month.isAfter(YearMonth.from(to)); month = month.plusMonths(1)) {
            months.add(new Range(month.toString(), month.atDay(1), month.atEndOfMonth()));
        }
        return generateRanges(sheetId, user, months);
    }

    /** A period to generate: its name and its first and last days. */
    private record Range(String name, LocalDate first, LocalDate last) {
    }

    /** Adds each range as a period, leaving out one whose name is taken or whose days overlap a period. */
    private int generateRanges(String sheetId, String user, List<Range> ranges) {
        sheets.lock(sheetId);
        List<Period> existing = periods.findBySheetIdOrderByFromAsc(sheetId);
        int made = 0;
        for (Range range : ranges) {
            String name = range.name();
            LocalDate first = range.first();
            LocalDate last = range.last();
            if (existing.stream().anyMatch(p -> p.getName().equals(name) || p.overlaps(first, last))) {
                continue;
            }
            Period added = periods.saveAndFlush(new Period(sheetId, name, first, last));
            audit.recordOnCommit("PERIOD_ADDED sheet=" + sheetId + " by=" + user + " period=" + added.getName()
                    + " from=" + added.getFrom() + " to=" + added.getTo());
            made++;
        }
        return made;
    }

    /**
     * Close the period: its due-total now (the figures shown now of the claims whose due-by falls inside it that
     * counted by the status they had at the end of its last day, as their status logs record it,
     * less deferred claims and the unbound OPEN claims of a person whose retirement is reached;
     * n/a ones add nothing) is fixed and kept whatever the rates do later. Unknown: 404; already
     * closed: 409.
     */
    @Transactional
    public Period close(String sheetId, String user, String name) {
        // locked, so no claim inside the period changes while its total is being fixed
        sheets.lock(sheetId);
        Period period = periods.findBySheetIdAndName(sheetId, name)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such period"));
        access.refuseUnlessAllowed(sheetId, user, "close", "close a period");
        if (period.isClosed()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "period already closed");
        }
        return fix(sheetId, user, period, false, false);
    }

    /**
     * Soft-close the period: its due-total and every person's figure for it are fixed now, as a
     * close fixes them, but claims dated inside it may still be added and changed. Governed by the
     * close rule. Unknown: 404; already closed or soft-closed: 409.
     */
    @Transactional
    public Period softClose(String sheetId, String user, String name) {
        sheets.lock(sheetId);
        Period period = periods.findBySheetIdAndName(sheetId, name)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such period"));
        access.refuseUnlessAllowed(sheetId, user, "close", "close a period");
        if (period.isFixed()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "period already closed");
        }
        return fix(sheetId, user, period, false, true);
    }

    /**
     * Closes, in order of their to-dates, every open period whose to-date plus the sheet's grace
     * days is before its today, each exactly as a close by hand would, its audit line ending
     * auto=yes. The permission matrix's close rule governs closes by hand only: the closes a new
     * today sets off follow from the sheet's grace days (a viewer sets off none). Grace days blank: nothing is closed. Called
     * with the sheet locked, once its today has changed.
     */
    @Override
    public void todayChanged(String sheetId, String user, LocalDate today, LocalDate left) {
        Integer grace = settings.graceDays(sheetId);
        if (grace == null) {
            return;
        }
        // the user changed the today in the role they had on the day being left
        if (access.roleOn(sheetId, user, left) == Role.VIEWER) {
            return;
        }
        List<Period> due = periods.findBySheetIdOrderByFromAsc(sheetId).stream()
                .filter(p -> !p.isFixed() && p.getTo().plusDays(grace).isBefore(today))
                .sorted(Comparator.comparing(Period::getTo))
                .toList();
        for (Period period : due) {
            fix(sheetId, user, period, true, false);
        }
    }

    private Period fix(String sheetId, String user, Period period, boolean auto, boolean soft) {
        // a soft-closed period being closed has its figures fixed afresh
        personTotals.deleteByPeriod(period.getId());
        personTotals.flush();
        // each person's figure for the period, fixed for every person on the sheet now; the
        // period's total is the sum of them
        LocalDate today = sheets.today(sheetId);
        Map<Long, BigDecimal> byPerson = new LinkedHashMap<>();
        Map<Long, Person> persons = new HashMap<>();
        for (Person person : people.findBySheetIdOrderByPositionAscIdAsc(sheetId)) {
            byPerson.put(person.getId(), BigDecimal.ZERO.setScale(2));
            persons.put(person.getId(), person);
        }
        Map<Long, BigDecimal> carriedByPerson = new HashMap<>();
        // the periods ending before this one starts: a claim due inside one of them still OPEN or
        // PENDING at the end of this period's last day is carried into it
        List<Period> earlier = periods.findBySheetIdOrderByFromAsc(sheetId).stream()
                .filter(q -> q.getTo().isBefore(period.getFrom()))
                .toList();
        // each claim counts by the status it had at the end of the period's last day, by its log
        Map<Long, List<ClaimLogEntry>> logs = log.findBySheetIdOrderByIdAsc(sheetId).stream()
                .collect(Collectors.groupingBy(ClaimLogEntry::getClaimId));
        for (Claim claim : claims.findBySheetIdOrderByIdDesc(sheetId)) {
            boolean inside = period.contains(claim.getDueBy());
            boolean carried = !inside && earlier.stream().anyMatch(q -> q.contains(claim.getDueBy()));
            if (!inside && !carried) {
                continue;
            }
            Person person = persons.get(claim.getPersonId());
            ClaimStatus atEnd = ClaimLogEntry.statusAt(logs.get(claim.getId()), period.getTo(), claim.getStatus());
            if (person == null || !claim.countsAtEnd(atEnd, person, today)) {
                continue;   // not counting then, deferred, or an unbound OPEN claim of a retired person
            }
            if (carried && !atEnd.isOpen()) {
                continue;   // carried only while still OPEN or PENDING at the end of the period
            }
            BigDecimal figure = dues.shown(sheetId, person, claim, today);
            if (figure != null) {
                (inside ? byPerson : carriedByPerson).merge(person.getId(), figure, BigDecimal::add);
            }
        }
        // each person's opening balances for the period are carried into it too
        for (OpeningBalance o : openings.findByPeriodId(period.getId())) {
            if (persons.containsKey(o.getPersonId())) {
                carriedByPerson.merge(o.getPersonId(), o.getAmount(), BigDecimal::add);
            }
        }
        BigDecimal total = BigDecimal.ZERO.setScale(2);
        for (Map.Entry<Long, BigDecimal> e : byPerson.entrySet()) {
            total = total.add(e.getValue());
            personTotals.save(new PeriodPersonTotal(period.getId(), e.getKey(), e.getValue(),
                    carriedByPerson.getOrDefault(e.getKey(), BigDecimal.ZERO.setScale(2))));
        }
        // every pool member's cut for the period is fixed as it stands now
        poolCuts.freeze(sheetId, period.getId());
        if (soft) {
            period.softClose(total);
        } else {
            period.close(total);
        }
        Period closed = periods.saveAndFlush(period);
        audit.recordOnCommit((soft ? "PERIOD_SOFT_CLOSED" : "PERIOD_CLOSED") + " sheet=" + sheetId + " by=" + user + " period=" + closed.getName()
                + " total=" + total.toPlainString() + (auto ? " auto=yes" : ""));
        return closed;
    }

    /**
     * Reopen a closed or soft-closed period, by a steward only (403 otherwise): its due-total is live again, the
     * claims in it at their current figures. Unknown: 404; not closed or locked: 409.
     */
    @Transactional
    public Period reopen(String sheetId, String user, String name) {
        sheets.lock(sheetId);
        Period period = periods.findBySheetIdAndName(sheetId, name)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such period"));
        access.refuseUnlessAllowed(sheetId, user, "reopen", "reopen a period");
        if (!period.isFixed()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "period not closed");
        }
        if (period.isLocked()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "period locked");
        }
        period.reopen();
        personTotals.deleteByPeriod(period.getId());
        poolCuts.release(period.getId());
        Period reopened = periods.saveAndFlush(period);
        audit.recordOnCommit("PERIOD_REOPENED sheet=" + sheetId + " by=" + user + " period=" + reopened.getName());
        return reopened;
    }

    /**
     * Lock the period (it cannot then be reopened) or unlock it, by a steward only (403 otherwise).
     * Unknown: 404; locking a locked period or unlocking an unlocked one: 409.
     */
    @Transactional
    public Period lock(String sheetId, String user, String name, boolean lock) {
        sheets.lock(sheetId);
        Period period = periods.findBySheetIdAndName(sheetId, name)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such period"));
        access.refuseUnlessSteward(sheetId, user, lock ? "lock a period" : "unlock a period");
        if (period.isLocked() == lock) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, lock ? "period already locked" : "period not locked");
        }
        period.setLocked(lock);
        Period saved = periods.saveAndFlush(period);
        audit.recordOnCommit((lock ? "PERIOD_LOCKED" : "PERIOD_UNLOCKED") + " sheet=" + sheetId + " by=" + user
                + " period=" + saved.getName());
        return saved;
    }

    /** A period's cap: blank for none, else a whole number of at least 1 (400 otherwise). */
    private static Integer capOf(String cap) {
        if (cap == null || cap.isBlank()) {
            return null;
        }
        String text = cap.strip();
        if (!text.matches("\\d{1,9}") || Integer.parseInt(text) < 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "not a cap (a whole number of at least 1): " + cap);
        }
        return Integer.parseInt(text);
    }

    /** A whole year of four digits (400 otherwise). */
    private static int yearOf(String yearText) {
        if (yearText == null || !yearText.strip().matches("\\d{4}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "not a year: " + yearText);
        }
        return Integer.parseInt(yearText.strip());
    }

    private static LocalDate dateOf(String date) {
        try {
            return LocalDate.parse(date.strip());
        } catch (DateTimeParseException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "not a date: " + date);
        }
    }

    private static ResponseStatusException nameInUse() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "period name already in use");
    }
}
