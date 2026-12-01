package net.officefloor.hq.app.period;

import net.officefloor.hq.app.access.ViewerGuard;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.access.AccessService;
import net.officefloor.hq.app.access.Action;
import net.officefloor.hq.app.access.ActionRefusedException;
import net.officefloor.hq.app.access.Role;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimLogEntry;
import net.officefloor.hq.app.claim.ClaimLogRepository;
import net.officefloor.hq.app.claim.ClaimRepository;
import net.officefloor.hq.app.claim.ClaimStatus;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.pool.PoolCutHistory;
import net.officefloor.hq.app.pool.PoolService;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.ClaimSequenceRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PeriodService {

    private final PeriodRepository periods;
    private final SheetService sheets;
    private final ClaimRepository claims;
    private final PersonRepository people;
    private final RollupService rollup;
    private final Audit audit;
    private final AccessService access;
    private final ClaimLogRepository log;

    private final ViewerGuard viewers;
    private final PeriodOpeningRepository openings;
    private final PoolService pools;
    private final RolloverRepository rollovers;
    private final ClaimSequenceRepository sequences;

    public PeriodService(PeriodRepository periods, SheetService sheets, ClaimRepository claims,
            PersonRepository people, RollupService rollup, Audit audit, AccessService access,
            ClaimLogRepository log, ViewerGuard viewers, PeriodOpeningRepository openings,
            PoolService pools, RolloverRepository rollovers, ClaimSequenceRepository sequences) {
        this.rollovers = rollovers;
        this.sequences = sequences;
        this.openings = openings;
        this.pools = pools;
        this.viewers = viewers;
        this.log = log;
        this.access = access;
        this.periods = periods;
        this.sheets = sheets;
        this.claims = claims;
        this.people = people;
        this.rollup = rollup;
        this.audit = audit;
    }

    /** Close a period, fixing its due-total as it is now; refused when already closed. */
    @Transactional
    public Period close(String sheetId, String user, Long id) {
        viewers.requireEditor(sheetId, user);
        sheets.today(sheetId); // refuses a sheet never loaded
        Period period = periods.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new PeriodNotFoundException(sheetId, id));
        if (!access.may(sheetId, user.trim(), Action.close)) {
            throw new ActionRefusedException("Your role may not close the period " + period.getName());
        }
        period.close(personTotals(sheetId, period), personCarried(sheetId, period));
        period.fixPoolCuts(poolCuts(sheetId));
        periods.flush();
        audit.change("PERIOD_CLOSED", sheetId, user, "period=" + period.getName(),
                "total=" + period.getClosedTotal().toPlainString());
        return period;
    }

    /** Soft-close a period, fixing its figures as they are now while claims dated inside it can still
     *  change; refused for a role that may not close it and for a period already closed or soft-closed. */
    @Transactional
    public Period softClose(String sheetId, String user, Long id) {
        viewers.requireEditor(sheetId, user);
        sheets.today(sheetId); // refuses a sheet never loaded
        Period period = periods.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new PeriodNotFoundException(sheetId, id));
        if (!access.may(sheetId, user.trim(), Action.close)) {
            throw new ActionRefusedException("Your role may not close the period " + period.getName());
        }
        period.softClose(personTotals(sheetId, period), personCarried(sheetId, period));
        period.fixPoolCuts(poolCuts(sheetId));
        periods.flush();
        audit.change("PERIOD_SOFT_CLOSED", sheetId, user, "period=" + period.getName(),
                "total=" + period.getClosedTotal().toPlainString());
        return period;
    }

    /** Every pool member's cut as it stands now (each member with a cut, in every pool and crew). */
    private List<PeriodPoolCut> poolCuts(String sheetId) {
        List<PeriodPoolCut> cuts = new java.util.ArrayList<>();
        for (PoolService.Listed pool : pools.list(sheetId)) {
            for (PoolService.Member m : pool.members()) {
                if (m.cut() != null) {
                    cuts.add(new PeriodPoolCut(sheetId, pool.name(), PoolCutHistory.key(m), m.cut()));
                }
            }
        }
        return cuts;
    }

    /** Whether the date falls in a soft-closed period of the sheet. */
    @Transactional(readOnly = true)
    public boolean inSoftClosed(String sheetId, LocalDate date) {
        return periods.findBySheetIdOrderByFromAsc(sheetId).stream()
                .anyMatch(p -> p.isSoftClosed() && p.contains(date));
    }

    /** Close, in order of their to-dates, every open period whose to-date plus the sheet's grace days
     *  is before the sheet's today, each exactly as a close by hand would (with auto=yes on its audit
     *  line). Nothing when the grace days are blank. Called once the sheet's today has been changed. */
    @Transactional
    public void autoClose(String sheetId, String user, Integer graceDays) {
        if (graceDays == null) {
            return;
        }
        LocalDate today = sheets.today(sheetId);
        List<Period> due = periods.findBySheetIdOrderByFromAsc(sheetId).stream()
                .filter(p -> !p.isClosed() && !p.isSoftClosed() && p.getTo().plusDays(graceDays).isBefore(today))
                .sorted(java.util.Comparator.comparing(Period::getTo))
                .toList();
        for (Period period : due) {
            period.close(personTotals(sheetId, period), personCarried(sheetId, period));
            period.fixPoolCuts(poolCuts(sheetId));
            periods.flush();
            audit.change("PERIOD_CLOSED", sheetId, user, "period=" + period.getName(),
                    "total=" + period.getClosedTotal().toPlainString(), "auto=yes");
        }
    }

    /** Reopen a closed period, making its due-total live again; refused for anyone but a steward
     *  and for a period not closed. */
    @Transactional
    public Period reopen(String sheetId, String user, Long id) {
        viewers.requireEditor(sheetId, user);
        sheets.today(sheetId); // refuses a sheet never loaded
        Period period = periods.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new PeriodNotFoundException(sheetId, id));
        if (!access.may(sheetId, user.trim(), Action.reopen)) {
            throw new PeriodReopenRefusedException("Your role may not reopen the period " + period.getName());
        }
        period.reopen();
        periods.flush();
        audit.change("PERIOD_REOPENED", sheetId, user, "period=" + period.getName());
        return period;
    }

    /** Lock a period, so it cannot be reopened; refused for anyone but a steward and for a period already locked. */
    @Transactional
    public Period lock(String sheetId, String user, Long id) {
        Period period = lockable(sheetId, user, id);
        period.lock();
        periods.flush();
        audit.change("PERIOD_LOCKED", sheetId, user, "period=" + period.getName());
        return period;
    }

    /** Unlock a locked period; refused for anyone but a steward and for a period not locked. */
    @Transactional
    public Period unlock(String sheetId, String user, Long id) {
        Period period = lockable(sheetId, user, id);
        period.unlock();
        periods.flush();
        audit.change("PERIOD_UNLOCKED", sheetId, user, "period=" + period.getName());
        return period;
    }

    private Period lockable(String sheetId, String user, Long id) {
        viewers.requireEditor(sheetId, user);
        sheets.today(sheetId); // refuses a sheet never loaded
        Period period = periods.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new PeriodNotFoundException(sheetId, id));
        if (access.roleOf(sheetId, user.trim()) != Role.steward) {
            throw new PeriodLockRefusedException("Only a steward may lock or unlock the period " + period.getName());
        }
        return period;
    }

    /** Refuse a change to a claim dated inside a closed period of the sheet. */
    @Transactional(readOnly = true)
    public void requireOpen(String sheetId, LocalDate date) {
        for (Period period : periods.findBySheetIdOrderByFromAsc(sheetId)) {
            if (period.isClosed() && period.contains(date)) {
                throw new PeriodClosedException("The period " + period.getName() + " is closed");
            }
        }
    }

    /** Refuse opening the claim when the period it belongs to caps open claims per person and its person
     *  already has that many OPEN or PENDING claims in it. */
    @Transactional(readOnly = true)
    public void requireUnderCap(String sheetId, Claim claim) {
        LocalDate on = claim.getPeriodDate();
        for (Period period : periods.findBySheetIdOrderByFromAsc(sheetId)) {
            if (period.getCap() == null || !period.contains(on)) {
                continue;
            }
            long held = claims.findBySheetIdAndPersonIdOrderByIdDesc(sheetId, claim.getPersonId()).stream()
                    .filter(c -> !c.getId().equals(claim.getId()) && c.getStatus().isOutstanding()
                            && period.contains(c.getPeriodDate()))
                    .count();
            if (held >= period.getCap()) {
                throw new PeriodCapReachedException("The person already has " + held
                        + " open claims in the period " + period.getName() + ", its cap");
            }
        }
    }

    /** Each person's due-total for a period (by person id, every person on the sheet): the dues (each figure with its late
     *  charge, as shown now) of their claims dated in it that counted at the end of the period's last day (by the
     *  status their log records then), added up; a claim whose figure is n/a adds nothing. */
    private Map<Long, BigDecimal> personTotals(String sheetId, Period period) {
        Map<Long, Person> byId = people.findBySheetIdOrderByListPositionAscIdAsc(sheetId).stream()
                .collect(Collectors.toMap(Person::getId, Function.identity()));
        Map<Long, BigDecimal> sums = new HashMap<>();
        for (Long personId : byId.keySet()) {
            sums.put(personId, BigDecimal.ZERO.setScale(2));
        }
        LocalDate today = sheets.today(sheetId);
        Map<Long, ClaimStatus> asOfEnd = statusesAt(sheetId, period.getTo());
        for (Claim claim : claims.findBySheetIdOrderByIdDesc(sheetId)) {
            ClaimStatus then = asOfEnd.get(claim.getId());
            if (then == null || !then.counts() || !period.contains(claim.getPeriodDate())) {
                continue;
            }
            Person person = byId.get(claim.getPersonId());
            if (!RollupService.countsLive(person, claim, today)) {
                continue;
            }
            BigDecimal figure = claim.getSettledDue() != null ? claim.getSettledDue()
                    : person == null ? null : rollup.due(sheetId, person, claim);
            if (figure != null) {
                sums.merge(claim.getPersonId(), figure, BigDecimal::add);
            }
        }
        return sums;
    }

    /** Each person's carried figure for a period (by person id, every person on the sheet): the dues (as their rows
     *  show them now) of their claims that belong to a period of the sheet ending before this one starts and were
     *  still OPEN or PENDING at the end of this period's last day (by the status their log records then), added up,
     *  with their opening balance for the period; a claim whose figure is n/a adds nothing. */
    private Map<Long, BigDecimal> personCarried(String sheetId, Period period) {
        Map<Long, Person> byId = people.findBySheetIdOrderByListPositionAscIdAsc(sheetId).stream()
                .collect(Collectors.toMap(Person::getId, Function.identity()));
        Map<Long, BigDecimal> sums = new HashMap<>();
        for (Long personId : byId.keySet()) {
            sums.put(personId, BigDecimal.ZERO.setScale(2));
        }
        List<Period> earlier = periods.findBySheetIdOrderByFromAsc(sheetId).stream()
                .filter(p -> p.getTo().isBefore(period.getFrom())).toList();
        LocalDate today = sheets.today(sheetId);
        Map<Long, ClaimStatus> asOfEnd = statusesAt(sheetId, period.getTo());
        for (Claim claim : claims.findBySheetIdOrderByIdDesc(sheetId)) {
            ClaimStatus then = asOfEnd.get(claim.getId());
            if (then == null || !then.isOutstanding()
                    || earlier.stream().noneMatch(p -> p.contains(claim.getPeriodDate()))) {
                continue;
            }
            Person person = byId.get(claim.getPersonId());
            if (person == null || !RollupService.countsLive(person, claim, today)) {
                continue;
            }
            BigDecimal figure = claim.getSettledDue() != null ? claim.getSettledDue() : rollup.due(sheetId, person, claim);
            if (figure != null) {
                sums.merge(claim.getPersonId(), figure, BigDecimal::add);
            }
        }
        // each person's opening balance for the period is carried into it too
        for (PeriodOpening opening : openings.findByPeriodId(period.getId())) {
            if (byId.containsKey(opening.getPersonId())) {
                sums.merge(opening.getPersonId(), opening.getAmount(), BigDecimal::add);
            }
        }
        return sums;
    }

    /**
     * Each claim's status at the end of `day` (by claim id), as its status log records it: the status of
     * its last entry made on or before that day; a claim with log entries but none by then is absent
     * (it was added after). A claim with no log at all (made before the log was kept) keeps its status now.
     */
    private Map<Long, ClaimStatus> statusesAt(String sheetId, LocalDate day) {
        Map<Long, ClaimStatus> statuses = new HashMap<>();
        Set<Long> logged = new HashSet<>();
        for (ClaimLogEntry entry : log.findBySheetIdOrderByIdAsc(sheetId)) {
            logged.add(entry.getClaimId());
            if (!entry.getOn().isAfter(day)) {
                statuses.put(entry.getClaimId(), entry.getStatus());
            }
        }
        for (Claim claim : claims.findBySheetIdOrderByIdDesc(sheetId)) {
            if (!logged.contains(claim.getId())) {
                statuses.put(claim.getId(), claim.getStatus());
            }
        }
        return statuses;
    }

    /** The sheet's periods, by from-date. */
    @Transactional(readOnly = true)
    public List<Period> list(String sheetId) {
        sheets.today(sheetId); // refuses a sheet never loaded
        return periods.findBySheetIdOrderByFromAsc(sheetId);
    }

    /** Add a period (a null from-date is the sheet's today; a null cap is none); refused when its name is
     *  taken, its dates are reversed, it overlaps another or its cap is below 1. */
    @Transactional
    public Period add(String sheetId, String user, String name, LocalDate from, LocalDate to, Integer cap) {
        viewers.requireEditor(sheetId, user);
        if (cap != null && cap < 1) {
            throw new InvalidPeriodException("A period's cap must be a whole number of at least 1");
        }
        LocalDate today = sheets.today(sheetId);
        if (from == null) {
            from = today;
        }
        if (to.isBefore(from)) {
            throw new InvalidPeriodException("A period's to-date cannot be before its from-date");
        }
        if (periods.findBySheetIdAndNameKey(sheetId, Period.keyOf(name)).isPresent()) {
            throw new InvalidPeriodException("The period name " + name.trim() + " is already in use");
        }
        for (Period other : periods.findBySheetIdOrderByFromAsc(sheetId)) {
            if (other.overlaps(from, to)) {
                throw new InvalidPeriodException("The period overlaps " + other.getName());
            }
        }
        Period period = periods.saveAndFlush(new Period(sheetId, name, from, to, cap));
        if (cap == null) {
            audit.change("PERIOD_ADDED", sheetId, user, "period=" + period.getName(),
                    "from=" + period.getFrom(), "to=" + period.getTo());
        } else {
            audit.change("PERIOD_ADDED", sheetId, user, "period=" + period.getName(),
                    "from=" + period.getFrom(), "to=" + period.getTo(), "cap=" + cap);
        }
        return period;
    }

    /** Generate one period per calendar month from the from-date's month to the to-date's month (a null
     *  from-date is the sheet's today), each from the first to the last day of its month and named yyyy-mm;
     *  a month whose name is taken or whose days overlap a period on the sheet is left out. Refused when the
     *  to-date is before the from-date. Returns how many were made. */
    @Transactional
    public int generate(String sheetId, String user, LocalDate from, LocalDate to) {
        viewers.requireEditor(sheetId, user);
        LocalDate today = sheets.today(sheetId);
        if (from == null) {
            from = today;
        }
        if (to.isBefore(from)) {
            throw new InvalidPeriodException("The to-date cannot be before the from-date");
        }
        int made = 0;
        java.time.YearMonth last = java.time.YearMonth.from(to);
        for (java.time.YearMonth month = java.time.YearMonth.from(from); !month.isAfter(last); month = month.plusMonths(1)) {
            String name = String.format("%04d-%02d", month.getYear(), month.getMonthValue());
            LocalDate start = month.atDay(1);
            LocalDate end = month.atEndOfMonth();
            if (periods.findBySheetIdAndNameKey(sheetId, Period.keyOf(name)).isPresent()) {
                continue;
            }
            if (periods.findBySheetIdOrderByFromAsc(sheetId).stream().anyMatch(p -> p.overlaps(start, end))) {
                continue;
            }
            Period period = periods.saveAndFlush(new Period(sheetId, name, start, end));
            audit.change("PERIOD_ADDED", sheetId, user, "period=" + period.getName(),
                    "from=" + period.getFrom(), "to=" + period.getTo());
            made++;
        }
        return made;
    }

    /** Generate the twelve monthly periods of fiscal year FY`year` (from the first day of the sheet's
     *  fiscal start month in that calendar year), exactly as {@link #generate} does. Returns how many
     *  were made. */
    @Transactional
    public int generateFiscalYear(String sheetId, String user, int year) {
        viewers.requireEditor(sheetId, user);
        if (year < 1 || year > 9999) {
            throw new InvalidPeriodException("No fiscal year " + year);
        }
        LocalDate from = LocalDate.of(year, sheets.fiscalStartMonth(sheetId), 1);
        return generate(sheetId, user, from, from.plusMonths(12).minusDays(1));
    }

    /** Roll fiscal year FY`year` over: generate the next fiscal year's twelve monthly periods exactly as
     *  {@link #generateFiscalYear} does, then add each person's open figure at the end of the old year's last
     *  period (the dues of their claims that count, belonging to a period of the old year and OPEN or PENDING
     *  at that period's end) to their opening balance for the new year's first period. Refused for anyone but
     *  a steward, a bad year and a year with no periods. Returns how many periods were made. */
    @Transactional
    public int rollover(String sheetId, String user, int year) {
        viewers.requireEditor(sheetId, user);
        sheets.today(sheetId); // refuses a sheet never loaded
        if (access.roleOf(sheetId, user.trim()) != Role.steward) {
            throw new PeriodLockRefusedException("Only a steward may roll the year over");
        }
        if (year < 1 || year > 9998) {
            throw new InvalidPeriodException("No fiscal year " + year);
        }
        LocalDate oldFrom = LocalDate.of(year, sheets.fiscalStartMonth(sheetId), 1);
        LocalDate newFrom = oldFrom.plusMonths(12);
        LocalDate oldTo = newFrom.minusDays(1);
        List<Period> oldYear = periods.findBySheetIdOrderByFromAsc(sheetId).stream()
                .filter(p -> !p.getFrom().isBefore(oldFrom) && !p.getTo().isAfter(oldTo)).toList();
        if (oldYear.isEmpty()) {
            throw new InvalidPeriodException("The fiscal year FY" + year + " has no periods");
        }
        Period last = oldYear.stream().max(java.util.Comparator.comparing(Period::getTo)).orElseThrow();
        Map<Long, BigDecimal> open = personOpenAt(sheetId, oldYear, last.getTo());

        Set<Long> before = periods.findBySheetIdOrderByFromAsc(sheetId).stream().map(Period::getId)
                .collect(Collectors.toSet());
        int made = generateFiscalYear(sheetId, user, newFrom.getYear());
        List<Long> generated = periods.findBySheetIdOrderByFromAsc(sheetId).stream().map(Period::getId)
                .filter(id -> !before.contains(id)).toList();
        List<Rollover.Opening> added = new java.util.ArrayList<>();
        Period first = periods.findBySheetIdOrderByFromAsc(sheetId).stream()
                .filter(p -> p.contains(newFrom)).findFirst()
                .orElseThrow(() -> new InvalidPeriodException("The new fiscal year's first month overlaps another period"));
        // a year already rolled over (and not undone) has had its open figures carried: they are not carried twice
        boolean carried = rollovers.existsBySheetIdAndFiscalYearAndUndoneFalse(sheetId, year);
        for (Person person : carried ? List.<Person>of() : people.findBySheetIdOrderByListPositionAscIdAsc(sheetId)) {
            BigDecimal amount = open.get(person.getId());
            if (amount == null || amount.signum() == 0) {
                continue;
            }
            PeriodOpening opening = openings.findById(new PeriodOpening.Key(first.getId(), person.getId()))
                    .orElseGet(() -> new PeriodOpening(first.getId(), person.getId()));
            opening.add(amount);
            openings.saveAndFlush(opening);
            added.add(new Rollover.Opening(first.getId(), person.getId(), amount.setScale(2)));
            audit.change("OPENING_SET", sheetId, user, "name=" + person.getName(),
                    "period=" + first.getName(), "amount=" + amount.setScale(2).toPlainString());
        }
        rollovers.saveAndFlush(new Rollover(sheetId, user.trim(), sheets.today(sheetId), year, generated, added));
        audit.change("ROLLOVER", sheetId, user, "fy=FY" + year, "periods=" + made);
        // every period of the old year still open is soft-closed, in start-date order, as a soft close would
        for (Period period : oldYear) {
            if (period.isClosed() || period.isSoftClosed()) {
                continue;
            }
            period.softClose(personTotals(sheetId, period), personCarried(sheetId, period));
            period.fixPoolCuts(poolCuts(sheetId));
            periods.flush();
            audit.change("PERIOD_SOFT_CLOSED", sheetId, user, "period=" + period.getName(),
                    "total=" + period.getClosedTotal().toPlainString());
        }
        return made;
    }

    /** Undo the sheet's last rollover: the periods it generated are removed and the opening balances it
     *  added are taken back. Refused (writing nothing) for anyone but the steward who made it, on any
     *  sheet-today but the one it was made on, when it is already undone, and when a claim belongs to a
     *  period it generated. */
    @Transactional
    public void undoRollover(String sheetId, String user) {
        viewers.requireEditor(sheetId, user);
        LocalDate today = sheets.today(sheetId); // refuses a sheet never loaded
        String by = user.trim();
        if (access.roleOf(sheetId, by) != Role.steward) {
            throw new PeriodLockRefusedException("Only a steward may undo a rollover");
        }
        Rollover last = rollovers.findFirstBySheetIdOrderByIdDesc(sheetId)
                .filter(r -> !r.isUndone())
                .orElseThrow(() -> new RolloverUndoRefusedException("There is no rollover to undo"));
        if (!last.getMadeBy().equals(by)) {
            throw new RolloverUndoRefusedException("Only the steward who made the rollover may undo it");
        }
        if (!last.getMadeOn().equals(today)) {
            throw new RolloverUndoRefusedException("A rollover can be undone only on the day it was made");
        }
        List<Period> generated = periods.findAllById(last.getPeriodIds()).stream()
                .filter(p -> sheetId.equals(p.getSheetId())).toList();
        for (Claim claim : claims.findBySheetIdOrderByIdDesc(sheetId)) {
            if (generated.stream().anyMatch(p -> p.contains(claim.getPeriodDate()))) {
                throw new RolloverUndoRefusedException("A claim belongs to a period the rollover generated");
            }
        }
        Set<Long> removed = generated.stream().map(Period::getId).collect(Collectors.toSet());
        for (Rollover.Opening o : last.getOpenings()) {
            if (removed.contains(o.getPeriodId())) {
                continue;
            }
            openings.findById(new PeriodOpening.Key(o.getPeriodId(), o.getPersonId())).ifPresent(opening -> {
                opening.add(o.getAmount().negate());
                if (opening.getAmount().signum() == 0) {
                    openings.delete(opening);
                }
            });
        }
        if (!removed.isEmpty()) {
            openings.deleteAll(openings.findByPeriodIdIn(removed));
            sequences.deleteAll(sequences.findBySheetIdAndPeriodIdIn(sheetId, removed));
            periods.deleteAll(generated);
        }
        last.undo();
        rollovers.flush();
        periods.flush();
        audit.change("ROLLOVER_UNDONE", sheetId, user, "fy=FY" + last.getFiscalYear());
    }

    /** Each person's open figure at the end of `day` (by person id): the dues (as their rows show them now) of
     *  their claims that belong to one of the periods and were OPEN or PENDING then, added up; a claim whose
     *  figure is n/a adds nothing. */
    private Map<Long, BigDecimal> personOpenAt(String sheetId, List<Period> within, LocalDate day) {
        Map<Long, Person> byId = people.findBySheetIdOrderByListPositionAscIdAsc(sheetId).stream()
                .collect(Collectors.toMap(Person::getId, Function.identity()));
        Map<Long, BigDecimal> sums = new HashMap<>();
        LocalDate today = sheets.today(sheetId);
        Map<Long, ClaimStatus> asOfEnd = statusesAt(sheetId, day);
        for (Claim claim : claims.findBySheetIdOrderByIdDesc(sheetId)) {
            ClaimStatus then = asOfEnd.get(claim.getId());
            if (then == null || !then.isOutstanding()
                    || within.stream().noneMatch(p -> p.contains(claim.getPeriodDate()))) {
                continue;
            }
            Person person = byId.get(claim.getPersonId());
            if (person == null || !RollupService.countsLive(person, claim, today)) {
                continue;
            }
            BigDecimal figure = claim.getSettledDue() != null ? claim.getSettledDue() : rollup.due(sheetId, person, claim);
            if (figure != null) {
                sums.merge(claim.getPersonId(), figure, BigDecimal::add);
            }
        }
        return sums;
    }

    /** Generate the four calendar quarters of `year` as periods named yyyy-Q1 to yyyy-Q4, each from the first
     *  day of its first month to the last day of its third month; a quarter whose name is taken or whose days
     *  overlap a period on the sheet is left out, as the period form would refuse it. Returns how many were made. */
    @Transactional
    public int generateQuarters(String sheetId, String user, int year) {
        viewers.requireEditor(sheetId, user);
        if (year < 1 || year > 9999) {
            throw new InvalidPeriodException("No year " + year);
        }
        sheets.today(sheetId); // refuses a sheet never loaded
        int made = 0;
        for (int q = 1; q <= 4; q++) {
            String name = String.format("%04d-Q%d", year, q);
            LocalDate start = LocalDate.of(year, 3 * q - 2, 1);
            LocalDate end = start.plusMonths(3).minusDays(1);
            if (periods.findBySheetIdAndNameKey(sheetId, Period.keyOf(name)).isPresent()) {
                continue;
            }
            if (periods.findBySheetIdOrderByFromAsc(sheetId).stream().anyMatch(p -> p.overlaps(start, end))) {
                continue;
            }
            Period period = periods.saveAndFlush(new Period(sheetId, name, start, end));
            audit.change("PERIOD_ADDED", sheetId, user, "period=" + period.getName(),
                    "from=" + period.getFrom(), "to=" + period.getTo());
            made++;
        }
        return made;
    }
}
