package net.officefloor.hq.app.period;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PeriodService {

    private final PeriodRepository periods;
    private final PeriodPersonTotalRepository personTotals;
    private final SheetService sheets;
    private final Audit audit;

    public PeriodService(PeriodRepository periods, PeriodPersonTotalRepository personTotals, SheetService sheets,
            Audit audit) {
        this.periods = periods;
        this.personTotals = personTotals;
        this.sheets = sheets;
        this.audit = audit;
    }

    /** The sheet's periods, by from-date. */
    @Transactional(readOnly = true)
    public List<Period> list(String sheet) {
        sheets.today(sheet); // refuses an unknown sheet
        return periods.findBySheetIdOrderByFromAsc(sheet);
    }

    /**
     * The people's due-totals fixed when the periods were closed or soft-closed: by period id, then
     * person id. Such a period has an entry (possibly empty); an open one has none.
     */
    @Transactional(readOnly = true)
    public Map<Long, Map<Long, BigDecimal>> fixedPersonTotals(List<Period> sheetPeriods) {
        Map<Long, Map<Long, BigDecimal>> out = new HashMap<>();
        List<Long> closed = sheetPeriods.stream().filter(Period::isFixed).map(Period::getId).toList();
        if (closed.isEmpty()) {
            return out;
        }
        closed.forEach(id -> out.put(id, new HashMap<>()));
        for (PeriodPersonTotal t : personTotals.findByPeriodIdIn(closed)) {
            out.get(t.getPeriodId()).put(t.getPersonId(), t.getTotal());
        }
        return out;
    }

    /**
     * The people's carried figures fixed when the periods were closed or soft-closed: by period id,
     * then person id. Such a period has an entry (possibly empty); an open one has none. A row
     * fixed before carried figures were fixed has no carried figure, and is left out.
     */
    @Transactional(readOnly = true)
    public Map<Long, Map<Long, BigDecimal>> fixedPersonCarried(List<Period> sheetPeriods) {
        Map<Long, Map<Long, BigDecimal>> out = new HashMap<>();
        List<Long> closed = sheetPeriods.stream().filter(Period::isFixed).map(Period::getId).toList();
        if (closed.isEmpty()) {
            return out;
        }
        closed.forEach(id -> out.put(id, new HashMap<>()));
        for (PeriodPersonTotal t : personTotals.findByPeriodIdIn(closed)) {
            out.get(t.getPeriodId()).put(t.getPersonId(), t.getCarried());
        }
        return out;
    }

    /** The period whose dates contain the date, or null. */
    public static Period of(List<Period> periods, LocalDate date) {
        for (Period p : periods) {
            if (p.contains(date)) {
                return p;
            }
        }
        return null;
    }

    /**
     * Adds a period (a null from-date is the sheet's today); refused when the name is taken on the sheet, the to-date is before the
     * from-date, or it shares a day with another period. Writes PERIOD_ADDED.
     */
    @Transactional
    public Period add(String sheet, String user, String name, LocalDate fromDate, LocalDate to) {
        return add(sheet, user, name, fromDate, to, null);
    }

    /**
     * As {@link #add(String, String, String, LocalDate, LocalDate)}, capping the OPEN or PENDING claims a
     * person may have in the period (null: no cap; otherwise at least 1); PERIOD_ADDED ends cap=<n>.
     */
    @Transactional
    public Period add(String sheet, String user, String name, LocalDate fromDate, LocalDate to, Integer cap) {
        sheets.lock(sheet);
        if (cap != null && cap < 1) {
            throw new PeriodRefusedException("The claim cap must be a whole number, at least 1");
        }
        LocalDate from = fromDate != null ? fromDate : sheets.today(sheet);
        String n = name.strip();
        if (to.isBefore(from)) {
            throw new PeriodRefusedException("The to-date is before the from-date");
        }
        for (Period p : periods.findBySheetIdOrderByFromAsc(sheet)) {
            if (p.getName().equals(n)) {
                throw new PeriodRefusedException("The name " + n + " is already in use");
            }
            if (p.overlaps(from, to)) {
                throw new PeriodRefusedException("The period overlaps " + p.getName());
            }
        }
        Period period = periods.saveAndFlush(new Period(sheet, n, from, to, cap));
        audit.recordOnCommit("PERIOD_ADDED sheet=" + sheet + " by=" + user.strip() + " period=" + n + " from="
                + from + " to=" + to + (cap != null ? " cap=" + cap : ""));
        return period;
    }

    /**
     * Generates one period per calendar month from the from-date's month to the to-date's month
     * (a null from-date is the sheet's today), each from the first to the last day of its month and
     * named yyyy-mm. A month whose name is taken or whose days overlap a period is left out.
     * Refused when the to-date is before the from-date. Writes PERIOD_ADDED for each one made.
     */
    @Transactional
    public List<Period> generate(String sheet, String user, LocalDate fromDate, LocalDate to) {
        sheets.lock(sheet);
        LocalDate from = fromDate != null ? fromDate : sheets.today(sheet);
        if (to.isBefore(from)) {
            throw new PeriodRefusedException("The to-date is before the from-date");
        }
        List<Period> existing = new ArrayList<>(periods.findBySheetIdOrderByFromAsc(sheet));
        List<Period> made = new ArrayList<>();
        YearMonth last = YearMonth.from(to);
        for (YearMonth m = YearMonth.from(from); !m.isAfter(last); m = m.plusMonths(1)) {
            String name = m.toString();
            LocalDate start = m.atDay(1);
            LocalDate end = m.atEndOfMonth();
            boolean clash = existing.stream().anyMatch(p -> p.getName().equals(name) || p.overlaps(start, end));
            if (clash) {
                continue;
            }
            Period period = periods.saveAndFlush(new Period(sheet, name, start, end));
            existing.add(period);
            made.add(period);
            audit.recordOnCommit("PERIOD_ADDED sheet=" + sheet + " by=" + user.strip() + " period=" + name
                    + " from=" + start + " to=" + end);
        }
        return made;
    }

    /**
     * Generates the four calendar quarters of the year, named <yyyy>-Q1 to <yyyy>-Q4, each as
     * {@link #add} would add it: a quarter whose name is taken or whose days overlap a period is
     * left out. Writes PERIOD_ADDED for each one made.
     */
    @Transactional
    public List<Period> generateQuarters(String sheet, String user, int year) {
        sheets.lock(sheet);
        List<Period> existing = new ArrayList<>(periods.findBySheetIdOrderByFromAsc(sheet));
        List<Period> made = new ArrayList<>();
        for (int q = 1; q <= 4; q++) {
            String name = year + "-Q" + q;
            LocalDate start = LocalDate.of(year, (q - 1) * 3 + 1, 1);
            LocalDate end = start.plusMonths(3).minusDays(1);
            boolean clash = existing.stream().anyMatch(p -> p.getName().equals(name) || p.overlaps(start, end));
            if (clash) {
                continue;
            }
            Period period = periods.saveAndFlush(new Period(sheet, name, start, end));
            existing.add(period);
            made.add(period);
            audit.recordOnCommit("PERIOD_ADDED sheet=" + sheet + " by=" + user.strip() + " period=" + name
                    + " from=" + start + " to=" + end);
        }
        return made;
    }

    /** The month (1 to 12) the sheet's fiscal year starts in. */
    @Transactional(readOnly = true)
    public int fiscalStartMonth(String sheet) {
        return sheets.fiscalStartMonth(sheet);
    }

    /** Generates the twelve monthly periods of fiscal year FY<year>, as {@link #generate} does. */
    @Transactional
    public List<Period> generateFiscalYear(String sheet, String user, int year) {
        LocalDate from = LocalDate.of(year, sheets.fiscalStartMonth(sheet), 1);
        return generate(sheet, user, from, from.plusYears(1).minusDays(1));
    }

    /** Removes the sheet's periods with the ids (an undone rollover); writes nothing to the audit file. */
    @Transactional
    public void remove(String sheet, java.util.Collection<Long> ids) {
        periods.deleteAllByIdInBatch(periods.findAllById(ids).stream()
                .filter(p -> sheet.equals(p.getSheetId())).map(Period::getId).toList());
    }

    /** The closed period whose dates contain the date, or null. */
    @Transactional(readOnly = true)
    public Period closedOn(String sheet, LocalDate date) {
        Period p = of(periods.findBySheetIdOrderByFromAsc(sheet), date);
        return p != null && p.isClosed() ? p : null;
    }

    /** The soft-closed period whose dates contain the date, or null. */
    @Transactional(readOnly = true)
    public Period softClosedOn(String sheet, LocalDate date) {
        Period p = of(periods.findBySheetIdOrderByFromAsc(sheet), date);
        return p != null && p.isSoftClosed() ? p : null;
    }

    /** Refuses a change to a claim whose due-by (the date given) is inside a closed period. */
    public void requireOpen(String sheet, LocalDate date) {
        Period p = closedOn(sheet, date);
        if (p != null) {
            throw new PeriodClosedException(p.getName());
        }
    }

    /** The sheet's period of that name; refused when there is none. */
    public Period require(String sheet, String name) {
        return periods.findBySheetIdOrderByFromAsc(sheet).stream().filter(p -> p.getName().equals(name))
                .findFirst().orElseThrow(() -> new PeriodRefusedException("No period " + name));
    }
}
