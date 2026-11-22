package net.officefloor.hq.app.rollover;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.access.AccessService;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimService;
import net.officefloor.hq.app.due.DueService;
import net.officefloor.hq.app.opening.OpeningService;
import net.officefloor.hq.app.period.Period;
import net.officefloor.hq.app.period.PeriodCloseService;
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
 * period (see {@link DueService#openAt}) to their carried figure for the new year's first period (when
 * the rollover generated it) as
 * an opening balance (OPENING_SET; a person with 0.00 gets none), and writes ROLLOVER; then soft-closes
 * every period of the old year still open, in start-date order (PERIOD_SOFT_CLOSED each). Refused when
 * the old year has no periods on the sheet. Each rollover is logged so the last one can be undone
 * (see {@link #undo}).
 */
@Service
public class RolloverService {

    private final PeriodService periods;
    private final DueService dues;
    private final OpeningService openings;
    private final PersonService people;
    private final SheetService sheets;
    private final AccessService access;
    private final ClaimService claims;
    private final RolloverLogRepository log;
    private final PeriodCloseService closes;
    private final Audit audit;

    public RolloverService(PeriodService periods, DueService dues, OpeningService openings, PersonService people,
            SheetService sheets, AccessService access, ClaimService claims, RolloverLogRepository log, PeriodCloseService closes, Audit audit) {
        this.closes = closes;
        this.claims = claims;
        this.log = log;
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
        List<Period> generated = periods.generateFiscalYear(sheet, user, year + 1);
        int made = generated.size();
        List<Long> openingIds = new ArrayList<>();
        Period first = generated.stream()
                .filter(p -> Sheet.fiscalYearOf(p.getFrom(), start).equals(newFy))
                .min(Comparator.comparing(Period::getFrom)).orElse(null);
        if (first != null) {
            for (Person p : people.list(sheet)) {
                BigDecimal amount = open.get(p.getId());
                if (amount != null && amount.signum() > 0) {
                    openingIds.add(openings.add(sheet, user, p, first, amount));
                }
            }
        }
        log.save(new RolloverLog(sheet, user.strip(), sheets.today(sheet), oldFy,
                generated.stream().map(Period::getId).toList(), openingIds));
        audit.recordOnCommit("ROLLOVER sheet=" + sheet + " by=" + user.strip() + " fy=" + oldFy + " periods=" + made);
        closes.softCloseOpen(sheet, user, old);
        return made;
    }

    /**
     * Undoes the sheet's last rollover: removes the periods it generated and takes back the opening
     * balances it set, writing ROLLOVER_UNDONE. Only the steward who made it may, on the same
     * sheet-today it was made. Refused when there is none (or it is already undone), when a claim now
     * belongs to (is due within) a period it generated, or when such a period is closed, soft-closed or
     * carries another opening balance.
     */
    @Transactional
    public void undo(String sheet, String user) {
        sheets.lock(sheet);
        sheets.requireNotArchived(sheet);
        String by = user.strip();
        if (!access.isSteward(sheet, by)) {
            throw new RolloverRefusedException("Only a steward may undo a rollover");
        }
        RolloverLog last = log.findFirstBySheetIdOrderByIdDesc(sheet)
                .filter(l -> !l.isUndone())
                .orElseThrow(() -> new RolloverRefusedException("There is no rollover to undo"));
        if (!last.getMadeBy().equals(by)) {
            throw new RolloverRefusedException("Only the steward who made the rollover may undo it");
        }
        if (!last.getMadeOn().equals(sheets.today(sheet))) {
            throw new RolloverRefusedException("A rollover can only be undone on the day it was made");
        }
        List<Long> ids = last.getPeriodIds();
        List<Period> made = periods.list(sheet).stream().filter(p -> ids.contains(p.getId())).toList();
        if (made.stream().anyMatch(p -> p.isClosed() || p.isSoftClosed() || p.isLocked())) {
            throw new RolloverRefusedException("A period the rollover made has been closed");
        }
        for (Claim c : claims.list(sheet)) {
            LocalDate on = c.getDueBy() != null ? c.getDueBy() : c.getDate();
            if (on != null && made.stream().anyMatch(p -> p.contains(on))) {
                throw new RolloverRefusedException("A claim now belongs to a period the rollover made");
            }
        }
        List<Long> openingIds = last.getOpeningIds();
        if (openings.anyOnPeriodsBesides(sheet, ids, openingIds)) {
            throw new RolloverRefusedException("A period the rollover made has another opening balance");
        }
        openings.remove(sheet, openingIds);
        periods.remove(sheet, ids);
        last.markUndone();
        audit.recordOnCommit("ROLLOVER_UNDONE sheet=" + sheet + " by=" + by + " fy=" + last.getFy());
    }
}
