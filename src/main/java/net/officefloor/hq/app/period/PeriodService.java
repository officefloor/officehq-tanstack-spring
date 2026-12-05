package net.officefloor.hq.app.period;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.pool.PoolService;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.settings.SettingsService;
import net.officefloor.hq.app.sheet.SheetRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** The periods on each sheet. */
@Service
public class PeriodService {

    private final PeriodRepository periods;
    private final SheetService sheets;
    private final SheetRepository sheetRows;
    private final Audit audit;
    private final RollupService rollup;
    private final SettingsService settings;
    private final PersonRepository people;
    private final PoolService pools;
    private final RolloverRepository rollovers;
    private final net.officefloor.hq.app.claim.ClaimRepository claims;

    public PeriodService(PeriodRepository periods, SheetService sheets, SheetRepository sheetRows, Audit audit,
            RollupService rollup, SettingsService settings, PersonRepository people, PoolService pools,
            RolloverRepository rollovers, net.officefloor.hq.app.claim.ClaimRepository claims) {
        this.rollovers = rollovers;
        this.claims = claims;
        this.pools = pools;
        this.people = people;
        this.rollup = rollup;
        this.settings = settings;
        this.periods = periods;
        this.sheets = sheets;
        this.sheetRows = sheetRows;
        this.audit = audit;
    }

    /** The sheet's periods, by from-date. */
    @Transactional
    public List<Period> list(String sheetId, String user) {
        sheets.load(sheetId, user);
        return periods.findBySheetIdOrderByFromAscIdAsc(sheetId);
    }

    /**
     * Add a period. Refused (400) when the to-date is before the from-date, (409) when the name is
     * already used on the sheet or the dates overlap another period.
     */
    @Transactional
    public Period add(String sheetId, String user, String name, LocalDate from, LocalDate to, Integer cap) {
        sheets.load(sheetId, user);
        sheetRows.lockById(sheetId);
        String n = name.trim();
        if (to.isBefore(from)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A period's to-date is on or after its from-date.");
        }
        if (periods.existsBySheetIdAndNameIgnoreCase(sheetId, n)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A period with this name is already on the sheet.");
        }
        if (periods.findBySheetIdOrderByFromAscIdAsc(sheetId).stream().anyMatch(p -> p.overlaps(from, to))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A period may not overlap another period.");
        }
        if (cap != null && cap < 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A period's cap is a whole number of at least 1.");
        }
        Period saved = periods.saveAndFlush(new Period(sheetId, n, from, to, cap));
        if (saved.getCap() == null) {
            audit.change("PERIOD_ADDED", sheetId, user, "period=" + saved.getName(), "from=" + saved.getFrom(),
                    "to=" + saved.getTo());
        } else {
            audit.change("PERIOD_ADDED", sheetId, user, "period=" + saved.getName(), "from=" + saved.getFrom(),
                    "to=" + saved.getTo(), "cap=" + saved.getCap());
        }
        return saved;
    }

    /**
     * Generate one period per calendar month from the from-date's month to the to-date's month, each
     * from the first to the last day of its month and named yyyy-mm, each written as PERIOD_ADDED. A
     * month whose name is already a period, or whose days overlap a period on the sheet, is left out.
     * A blank from-date (or to-date) is the sheet's today. Refused (400) when the to-date is before
     * the from-date. Returns how many were made.
     */
    @Transactional
    public int generate(String sheetId, String user, LocalDate from, LocalDate to) {
        LocalDate today = sheets.load(sheetId, user).getToday();
        sheetRows.lockById(sheetId);
        LocalDate f = from == null ? today : from;
        LocalDate t = to == null ? today : to;
        if (t.isBefore(f)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The to-date is on or after the from-date.");
        }
        List<Period> existing = new java.util.ArrayList<>(periods.findBySheetIdOrderByFromAscIdAsc(sheetId));
        int made = 0;
        for (java.time.YearMonth m = java.time.YearMonth.from(f); !m.isAfter(java.time.YearMonth.from(t)); m = m.plusMonths(1)) {
            String name = String.format("%04d-%02d", m.getYear(), m.getMonthValue());
            if (addGenerated(sheetId, user, existing, name, m.atDay(1), m.atEndOfMonth())) {
                made++;
            }
        }
        return made;
    }

    /**
     * Generate the four calendar quarters of {@code year}, named yyyy-Q1 to yyyy-Q4, each as the
     * period form would add it (written as PERIOD_ADDED); a quarter whose name is already a period,
     * or whose days overlap a period on the sheet, is left out. A null year is the year of the
     * sheet's today. Returns how many were made.
     */
    @Transactional
    public int generateQuarters(String sheetId, String user, Integer year) {
        LocalDate today = sheets.load(sheetId, user).getToday();
        sheetRows.lockById(sheetId);
        int y = year == null ? today.getYear() : year;
        List<Period> existing = new java.util.ArrayList<>(periods.findBySheetIdOrderByFromAscIdAsc(sheetId));
        int made = 0;
        for (int q = 1; q <= 4; q++) {
            LocalDate start = LocalDate.of(y, q * 3 - 2, 1);
            LocalDate end = start.plusMonths(3).minusDays(1);
            if (addGenerated(sheetId, user, existing, String.format("%04d-Q%d", y, q), start, end)) {
                made++;
            }
        }
        return made;
    }

    /** Add a generated period unless its name is taken or its days overlap one already there. */
    private boolean addGenerated(String sheetId, String user, List<Period> existing, String name, LocalDate start,
            LocalDate end) {
        if (existing.stream().anyMatch(p -> p.getName().equalsIgnoreCase(name) || p.overlaps(start, end))) {
            return false;
        }
        Period saved = periods.saveAndFlush(new Period(sheetId, name, start, end));
        existing.add(saved);
        audit.change("PERIOD_ADDED", sheetId, user, "period=" + saved.getName(), "from=" + saved.getFrom(),
                "to=" + saved.getTo());
        return true;
    }

    /**
     * Generate a fiscal year's twelve monthly periods exactly as {@link #generate} does, from the
     * first day of the sheet's fiscal start month in {@code year} to the day before the next fiscal
     * year starts; a null year is the fiscal year of the sheet's today. Returns how many were made.
     */
    @Transactional
    public int generateFiscalYear(String sheetId, String user, Integer year) {
        var sheet = sheets.load(sheetId, user);
        int fy = year == null ? sheet.fiscalYearOf(sheet.getToday()) : year;
        LocalDate from = LocalDate.of(fy, sheet.getFiscalStartMonth(), 1);
        return generate(sheetId, user, from, from.plusYears(1).minusDays(1));
    }

    /**
     * Roll fiscal year {@code year} over: generate the next fiscal year's twelve periods exactly as
     * {@link #generateFiscalYear} does; then add each person's open figure at the end of the old
     * year's last period (their counting claims belonging to a period of the old year, OPEN or
     * PENDING at that period's end) to their opening balance for the new year's first period, each
     * written as OPENING_SET (none for a figure of 0.00); then ROLLOVER fy=FY&lt;year&gt; periods=&lt;made&gt;; then every period of the old year still open
     * is soft-closed, in start-date order, as {@link #softClose} would (PERIOD_SOFT_CLOSED).
     * A period belongs to a fiscal year when its from-date is inside it. Refused (403) for anyone
     * but a steward, (409) when the old year has no periods. Returns how many periods were made.
     */
    @Transactional
    public int rollover(String sheetId, String user, int year) {
        var sheet = sheets.load(sheetId, user);
        sheetRows.lockById(sheetId);
        if (settings.roleOf(sheetId, user) != net.officefloor.hq.app.settings.Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only a steward may roll the year over.");
        }
        List<Period> oldYear = inFiscalYear(sheetId, sheet.getFiscalStartMonth(), year);
        if (oldYear.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The fiscal year has no periods.");
        }
        Period last = oldYear.stream().max(java.util.Comparator.comparing(Period::getTo).thenComparing(Period::getId))
                .orElseThrow();
        Map<Long, Long> open = rollup.openFigures(sheetId, oldYear, last.getTo());
        java.util.Set<Long> before = new java.util.HashSet<>();
        periods.findBySheetIdOrderByFromAscIdAsc(sheetId).forEach(p -> before.add(p.getId()));
        int made = generateFiscalYear(sheetId, user, year + 1);
        List<Long> generated = periods.findBySheetIdOrderByFromAscIdAsc(sheetId).stream().map(Period::getId)
                .filter(id -> !before.contains(id)).toList();
        List<Rollover.Opening> set = new java.util.ArrayList<>();
        // A year already rolled over (and not undone since) has carried its figures: none again.
        boolean carriedBefore = rollovers.existsBySheetIdAndFyAndUndoneFalse(sheetId, year);
        Period first = inFiscalYear(sheetId, sheet.getFiscalStartMonth(), year + 1).stream().findFirst().orElse(null);
        if (first != null && !carriedBefore) {
            for (Person p : people.findBySheetIdOrderByListPositionAscIdAsc(sheetId)) {
                long cents = open.getOrDefault(p.getId(), 0L);
                if (cents == 0) {
                    continue;
                }
                BigDecimal amount = BigDecimal.valueOf(cents, 2);
                first.addOpening(p.getId(), amount);
                periods.saveAndFlush(first);
                set.add(new Rollover.Opening(first.getId(), p.getId(), amount));
                audit.change("OPENING_SET", sheetId, user, "name=" + p.getName(), "period=" + first.getName(),
                        "amount=" + amount.toPlainString());
            }
        }
        rollovers.saveAndFlush(new Rollover(sheetId, user, sheet.getToday(), year, generated, set));
        audit.change("ROLLOVER", sheetId, user, "fy=FY" + year, "periods=" + made);
        // every period of the old year still open is soft-closed, in start-date order
        for (Period p : inFiscalYear(sheetId, sheet.getFiscalStartMonth(), year)) {
            if (!p.isClosed()) {
                close(sheetId, user, p, false, true);
            }
        }
        return made;
    }

    /**
     * Undo the sheet's last rollover: remove the periods it generated and take back the opening
     * balances it set, written as ROLLOVER_UNDONE fy=FY&lt;old year&gt;. Refused (409) when there is no
     * rollover to undo (none, or the last one already undone), (403) for anyone but the steward who
     * made it, (409) on a later sheet-today than the one it was made on, and (409) when a claim
     * (in any state) now belongs to one of the periods it generated (contains its due-by or date).
     */
    @Transactional
    public void undoRollover(String sheetId, String user) {
        var sheet = sheets.load(sheetId, user);
        sheetRows.lockById(sheetId);
        Rollover last = rollovers.findFirstBySheetIdOrderByIdDesc(sheetId)
                .filter(r -> !r.isUndone())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "There is no rollover to undo."));
        if (!last.getMadeBy().equals(user)
                || settings.roleOf(sheetId, user) != net.officefloor.hq.app.settings.Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only the steward who rolled the year over may undo it.");
        }
        if (!last.getMadeOn().equals(sheet.getToday())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A rollover may only be undone on the day it was made.");
        }
        java.util.Set<Long> generatedIds = new java.util.HashSet<>(last.getPeriodIds());
        List<Period> generated = periods.findBySheetIdOrderByFromAscIdAsc(sheetId).stream()
                .filter(p -> generatedIds.contains(p.getId())).toList();
        boolean claimed = claims.findBySheetIdOrderByIdDesc(sheetId).stream().anyMatch(c -> generated.stream()
                .anyMatch(p -> (c.getDueBy() != null && p.contains(c.getDueBy()))
                        || (c.getDate() != null && p.contains(c.getDate()))));
        if (claimed) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A claim now belongs to a period the rollover made.");
        }
        for (Rollover.Opening o : last.getOpenings()) {
            if (generatedIds.contains(o.periodId())) {
                continue;
            }
            periods.findByIdAndSheetId(o.periodId(), sheetId).ifPresent(p -> {
                p.addOpening(o.personId(), o.amount().negate());
                if (p.openingOf(o.personId()).signum() == 0) {
                    p.getOpenings().remove(o.personId());
                }
                periods.saveAndFlush(p);
            });
        }
        periods.deleteAll(generated);
        periods.flush();
        last.markUndone();
        rollovers.saveAndFlush(last);
        audit.change("ROLLOVER_UNDONE", sheetId, user, "fy=FY" + last.getFy());
    }

    /** The sheet's periods whose from-date is inside fiscal year {@code year}, by from-date. */
    private List<Period> inFiscalYear(String sheetId, int startMonth, int year) {
        LocalDate start = LocalDate.of(year, startMonth, 1);
        LocalDate end = start.plusYears(1);
        return periods.findBySheetIdOrderByFromAscIdAsc(sheetId).stream()
                .filter(p -> !p.getFrom().isBefore(start) && p.getFrom().isBefore(end)).toList();
    }

    /**
     * Close a period (open or soft-closed), fixing its due-total, and every pool member's cut for
     * it, as the screen shows them now. Refused
     * (403) for a role the permission matrix does not allow, (409) when it is already closed outright.
     */
    @Transactional
    public Period close(String sheetId, String user, long id) {
        sheets.load(sheetId, user);
        sheetRows.lockById(sheetId);
        Period period = periods.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such period"));
        settings.requireAllowed(sheetId, user, "close", "Your role may not close a period.");
        if (period.isHardClosed()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The period is already closed.");
        }
        return close(sheetId, user, period, false, false);
    }

    /**
     * Soft-close an open period: its due-total and each person's figure are fixed now, but claims
     * whose due-by is inside it may still be added and changed. Refused (403) for a role the permission matrix
     * does not allow to close, (409) when it is already closed or soft-closed.
     */
    @Transactional
    public Period softClose(String sheetId, String user, long id) {
        sheets.load(sheetId, user);
        sheetRows.lockById(sheetId);
        Period period = periods.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such period"));
        settings.requireAllowed(sheetId, user, "close", "Your role may not close a period.");
        if (period.isClosed()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The period is already closed.");
        }
        return close(sheetId, user, period, false, true);
    }

    /**
     * Close, in order of their to-dates, every open period whose to-date plus the sheet's grace days
     * is before the sheet's today (nothing when grace days are off); each as a close by hand would,
     * its PERIOD_CLOSED line carrying auto=yes.
     */
    @Transactional
    public void autoClose(String sheetId, String user) {
        net.officefloor.hq.app.sheet.Sheet sheet = sheets.load(sheetId, user);
        Integer grace = sheet.getGraceDays();
        if (grace == null) {
            return;
        }
        sheetRows.lockById(sheetId);
        LocalDate today = sheet.getToday();
        periods.findBySheetIdOrderByFromAscIdAsc(sheetId).stream()
                .filter(p -> !p.isClosed() && p.getTo().plusDays(grace).isBefore(today))
                .sorted(java.util.Comparator.comparing(Period::getTo).thenComparing(Period::getId))
                .forEach(p -> close(sheetId, user, p, true, false));
    }

    private Period close(String sheetId, String user, Period period, boolean auto, boolean softly) {
        Map<Long, String> personTotals = rollup.dueTotals(sheetId, period.getFrom(), period.getTo());
        Map<Long, BigDecimal> fixed = new LinkedHashMap<>();
        BigDecimal sum = BigDecimal.ZERO.setScale(2);
        for (Map.Entry<Long, String> e : personTotals.entrySet()) {
            BigDecimal t = new BigDecimal(e.getValue());
            fixed.put(e.getKey(), t);
            sum = sum.add(t);
        }
        Map<Long, BigDecimal> carried = new LinkedHashMap<>();
        rollup.carried(sheetId, period, periods.findBySheetIdOrderByFromAscIdAsc(sheetId))
                .forEach((person, c) -> carried.put(person, new BigDecimal(c)));
        // every pool member's cut as it stands now is fixed for the period
        Map<String, BigDecimal> poolCuts = sheetRows.findById(sheetId).map(pools::cutsNow).orElse(Map.of());
        String total = sum.toPlainString();
        if (!period.close(sum, fixed, carried, poolCuts, softly)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The period is already closed.");
        }
        Period saved = periods.saveAndFlush(period);
        if (softly) {
            audit.change("PERIOD_SOFT_CLOSED", sheetId, user, "period=" + saved.getName(), "total=" + total);
        } else if (auto) {
            audit.change("PERIOD_CLOSED", sheetId, user, "period=" + saved.getName(), "total=" + total, "auto=yes");
        } else {
            audit.change("PERIOD_CLOSED", sheetId, user, "period=" + saved.getName(), "total=" + total);
        }
        return saved;
    }

    /** One checked line of pasted openings. */
    private record OpeningLine(Person person, Period period, BigDecimal amount) {
    }

    /**
     * Paste opening balances: each non-blank line is name,period,amount — a person on the sheet (by
     * name or alias, as names are compared), a period on the sheet (by name, ignoring case) and an
     * amount of two decimals, 0.00 or more. Every line is checked first; any refused line (422)
     * refuses the whole paste, changing and writing nothing. Otherwise each line, in order, adds its
     * amount to the person's opening balance for the period (part of their carried figure; a closed
     * period keeps the figure fixed when it closed), written as OPENING_SET. Returns how many lines
     * went through.
     */
    @Transactional
    public int importOpenings(String sheetId, String user, String text) {
        sheets.load(sheetId, user);
        sheetRows.lockById(sheetId);
        List<String> lines = text == null ? List.of() : text.lines().filter(l -> !l.isBlank()).toList();
        if (lines.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, "Paste at least one line");
        }
        List<Period> sheetPeriods = periods.findBySheetIdOrderByFromAscIdAsc(sheetId);
        List<OpeningLine> parsed = new java.util.ArrayList<>();
        int n = 0;
        for (String line : lines) {
            n++;
            String[] parts = line.split(",", -1);
            if (parts.length != 3) {
                throw invalidOpening(n, "needs name,period,amount");
            }
            String name = parts[0];
            Person person = name.isBlank() ? null
                    : people.findOneGoingBy(sheetId, Person.keyOf(name)).orElse(null);
            if (person == null) {
                throw invalidOpening(n, "no person on the sheet goes by this name");
            }
            String periodName = parts[1].trim();
            Period period = sheetPeriods.stream().filter(p -> p.getName().equalsIgnoreCase(periodName)).findFirst()
                    .orElse(null);
            if (period == null) {
                throw invalidOpening(n, "no period on the sheet has this name");
            }
            String amount = parts[2].trim();
            if (!amount.matches("\\d{1,13}\\.\\d{2}")) {
                throw invalidOpening(n, "the amount must have two decimals, 0.00 or more");
            }
            parsed.add(new OpeningLine(person, period, new BigDecimal(amount)));
        }
        for (OpeningLine l : parsed) {
            l.period().addOpening(l.person().getId(), l.amount());
            periods.saveAndFlush(l.period());
            audit.change("OPENING_SET", sheetId, user, "name=" + l.person().getName(),
                    "period=" + l.period().getName(), "amount=" + l.amount().toPlainString());
        }
        return parsed.size();
    }

    private static ResponseStatusException invalidOpening(int n, String why) {
        return new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, "Line " + n + ": " + why);
    }

    /**
     * Reopen a closed or soft-closed period, so its due-total and its pool cuts are live again. Refused (403) for a role the
     * permission matrix does not allow (a steward only, by the standing rule), (409) when the period is not closed.
     */
    @Transactional
    public Period reopen(String sheetId, String user, long id) {
        sheets.load(sheetId, user);
        sheetRows.lockById(sheetId);
        Period period = periods.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such period"));
        settings.requireAllowed(sheetId, user, "reopen", "Your role may not reopen a period.");
        if (period.isLocked()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The period is locked.");
        }
        if (!period.reopen()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The period is not closed.");
        }
        Period saved = periods.saveAndFlush(period);
        audit.change("PERIOD_REOPENED", sheetId, user, "period=" + saved.getName());
        return saved;
    }

    /**
     * Lock (or unlock) a period, written as PERIOD_LOCKED (or PERIOD_UNLOCKED). Refused (403) for
     * anyone but a steward, (409) when the period is already locked (or not locked).
     */
    @Transactional
    public Period lock(String sheetId, String user, long id, boolean lock) {
        sheets.load(sheetId, user);
        sheetRows.lockById(sheetId);
        Period period = periods.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such period"));
        if (settings.roleOf(sheetId, user) != net.officefloor.hq.app.settings.Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    lock ? "Only a steward may lock a period." : "Only a steward may unlock a period.");
        }
        if (!period.setLocked(lock)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    lock ? "The period is already locked." : "The period is not locked.");
        }
        Period saved = periods.saveAndFlush(period);
        audit.change(lock ? "PERIOD_LOCKED" : "PERIOD_UNLOCKED", sheetId, user, "period=" + saved.getName());
        return saved;
    }

    /** Refuse (409) a change to a claim whose due-by is inside a period closed outright (a soft-closed one allows it). */
    public void requireOpen(String sheetId, LocalDate date) {
        if (date != null && periods.closedOn(sheetId, date)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The claim's due-by is inside a closed period.");
        }
    }

    /** Whether a soft-closed period on the sheet contains the date. */
    public boolean softClosedOn(String sheetId, LocalDate date) {
        return periodOn(sheetId, date).map(Period::isSoft).orElse(false);
    }

    /** The period whose dates contain the date, if any (periods never overlap). */
    public java.util.Optional<Period> periodOn(String sheetId, LocalDate date) {
        return periods.findBySheetIdOrderByFromAscIdAsc(sheetId).stream()
                .filter(p -> !date.isBefore(p.getFrom()) && !date.isAfter(p.getTo())).findFirst();
    }
}
