package net.officefloor.hq.app.rollover;

import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.access.AccessService;
import net.officefloor.hq.app.due.DueService;
import net.officefloor.hq.app.opening.OpeningService;
import net.officefloor.hq.app.period.Period;
import net.officefloor.hq.app.period.PeriodService;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonService;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Rolls a fiscal year over (a steward only): generates the next fiscal year's twelve periods as the
 * fiscal year generator does, then adds each person's open figure at the end of the old year's last
 * period (see {@link DueService#openAt}) to their carried figure for the new year's first period as
 * an opening balance (OPENING_SET; a person with 0.00 gets none), and writes ROLLOVER. Refused when
 * the old year has no periods on the sheet.
 */
@Service
public class RolloverService {

    private final PeriodService periods;
    private final DueService dues;
    private final OpeningService openings;
    private final PersonService people;
    private final SheetService sheets;
    private final AccessService access;
    private final Audit audit;

    public RolloverService(PeriodService periods, DueService dues, OpeningService openings, PersonService people,
            SheetService sheets, AccessService access, Audit audit) {
        this.periods = periods;
        this.dues = dues;
        this.openings = openings;
        this.people = people;
        this.sheets = sheets;
        this.access = access;
        this.audit = audit;
    }

    /** Rolls FY<year> over; how many periods were made. */
    @Transactional
    public int rollover(String sheet, String user, int year) {
        sheets.lock(sheet);
        if (!access.isSteward(sheet, user)) {
            throw new RolloverRefusedException("Only a steward may roll the year over");
        }
        int start = sheets.fiscalStartMonth(sheet);
        String oldFy = "FY" + year;
        String newFy = "FY" + (year + 1);
        List<Period> old = periods.list(sheet).stream()
                .filter(p -> Sheet.fiscalYearOf(p.getFrom(), start).equals(oldFy)).toList();
        if (old.isEmpty()) {
            throw new RolloverRefusedException("The year " + oldFy + " has no periods");
        }
        Period last = old.stream().max(Comparator.comparing(Period::getTo)).orElseThrow();
        Map<Long, BigDecimal> open = dues.openAt(sheet, old, last.getTo());
        int made = periods.generateFiscalYear(sheet, user, year + 1).size();
        Period first = periods.list(sheet).stream()
                .filter(p -> Sheet.fiscalYearOf(p.getFrom(), start).equals(newFy))
                .min(Comparator.comparing(Period::getFrom)).orElse(null);
        if (first != null) {
            for (Person p : people.list(sheet)) {
                BigDecimal amount = open.get(p.getId());
                if (amount != null && amount.signum() > 0) {
                    openings.add(sheet, user, p, first, amount);
                }
            }
        }
        audit.recordOnCommit("ROLLOVER sheet=" + sheet + " by=" + user.strip() + " fy=" + oldFy + " periods=" + made);
        return made;
    }
}
