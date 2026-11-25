package net.officefloor.hq.app.rollup;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimRepository;
import net.officefloor.hq.app.claim.LateCharge;
import net.officefloor.hq.app.claim.Rounding;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.rate.Rate;
import net.officefloor.hq.app.rate.RateRepository;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Works out each person's claimed and due-total, and the sheet's totals, as the screen shows them,
 * so a change can audit the figures it moved: a change takes a {@link #snapshot} before it alters
 * anything and hands it to {@link #recordChanges} once done, which records (on commit) one ROLLUP
 * line per person whose figures moved, in the order they were added, then a TOTALS line when the
 * sheet's totals moved.
 */
@Service
public class RollupService {

    /** A person's figures, as shown: two decimals, a due-total of none shown as n/a, held to the sheet's cap. */
    public record Figures(String name, String claimed, String dueTotal) {}

    /** Everyone's figures (by person id, in the order they were added) and the sheet's totals. */
    public record Snapshot(Map<Long, Figures> people, String claimedTotal, String dueTotal) {}

    private final PersonRepository people;
    private final ClaimRepository claims;
    private final RateRepository rates;
    private final SheetRepository sheets;
    private final Audit audit;

    public RollupService(PersonRepository people, ClaimRepository claims, RateRepository rates,
                         SheetRepository sheets, Audit audit) {
        this.people = people;
        this.claims = claims;
        this.rates = rates;
        this.sheets = sheets;
        this.audit = audit;
    }

    /**
     * Locks the sheet (so changes to it, and so their figures, follow one another) and takes its
     * figures as they stand. Call it before the change alters anything.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Snapshot snapshot(String sheetId) {
        sheets.findForUpdate(sheetId);
        return take(sheetId);
    }

    /** Records the figures the change moved since {@code before}, after the change's own lines. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordChanges(String sheetId, String user, Snapshot before) {
        people.flush();
        Snapshot after = take(sheetId);
        String prefix = " sheet=" + sheetId + " by=" + user.strip();
        for (Map.Entry<Long, Figures> e : after.people().entrySet()) {
            Figures now = e.getValue();
            Figures was = before.people().get(e.getKey());
            if (was == null || !was.claimed().equals(now.claimed()) || !was.dueTotal().equals(now.dueTotal())) {
                audit.recordOnCommit("ROLLUP" + prefix + " person=" + now.name()
                        + " claimed=" + now.claimed() + " due-total=" + now.dueTotal());
            }
        }
        if (!before.claimedTotal().equals(after.claimedTotal()) || !before.dueTotal().equals(after.dueTotal())) {
            audit.recordOnCommit("TOTALS" + prefix + " claimed-total=" + after.claimedTotal()
                    + " due-total=" + after.dueTotal());
        }
    }

    private Snapshot take(String sheetId) {
        LocalDate today = sheets.findById(sheetId).map(Sheet::getToday).orElse(null);
        Sheet sheet = sheets.findById(sheetId).orElse(null);
        BigDecimal floor = sheet == null ? BigDecimal.ZERO : sheet.getFloor();
        List<Claim> all = claims.findBySheetIdOrderByListedDescIdDesc(sheetId);
        Map<Long, Figures> figures = new LinkedHashMap<>();
        BigDecimal claimedTotal = money(BigDecimal.ZERO);
        BigDecimal dueTotal = money(BigDecimal.ZERO);
        for (Person person : people.findBySheetIdOrderByIdAsc(sheetId)) {
            List<Claim> counting = new ArrayList<>();
            for (Claim c : all) {
                if (Objects.equals(c.getPersonId(), person.getId()) && c.countsFor(person)) {
                    counting.add(c);
                }
            }
            BigDecimal claimed = money(BigDecimal.ZERO);
            for (Claim c : counting) {
                claimed = claimed.add(c.getAmount());
            }
            BigDecimal due = dueTotalOf(sheetId, person, counting, today, floor, sheet);
            if (sheet != null) {
                due = sheet.capped(due);
            }
            claimedTotal = claimedTotal.add(claimed);
            if (due != null) {
                dueTotal = dueTotal.add(due);
            }
            figures.put(person.getId(), new Figures(person.getName(), show(claimed),
                    due == null ? "n/a" : show(due)));
        }
        return new Snapshot(figures, show(claimedTotal), show(dueTotal));
    }

    /**
     * A person's due-total: the sum of their counting claims' figures (settled, else stated, else
     * live at the rate in force on the claim's date, at least the floor unless a correction; none adds nothing), each
     * with its late charge on top while OPEN or PENDING and overdue; a PENDING claim is never held to its statement figure. None (n/a) when the grade in force today
     * has no rate today and no counting claim has a figure. Not yet held to the sheet's cap.
     */
    private BigDecimal dueTotalOf(String sheetId, Person person, List<Claim> counting, LocalDate today,
                                  BigDecimal floor, Sheet sheet) {
        boolean rateToday = today != null && rates.inForce(sheetId, person.gradeOn(today), today).isPresent();
        boolean anyFixed = counting.stream().anyMatch(c -> c.getSettledDue() != null
                || (c.isBound() && c.getStatedDue() != null));
        BigDecimal sum = money(BigDecimal.ZERO);
        boolean anyFigure = false;
        for (Claim c : counting) {
            BigDecimal figure;
            if (c.getSettledDue() != null) {
                figure = c.getSettledDue();
            } else if (c.isBound()) {
                figure = c.getStatedDue();
            } else {
                figure = rates.inForce(sheetId, person.gradeOn(c.getDate()), c.getDate())
                        .map(Rate::getPct)
                        .map(pct -> {
                            BigDecimal d = Rounding.due(c.getAmount(), pct,
                                    Rounding.modeFor(sheet, Rounding.dateOf(c, claims)));
                            return c.isCorrection() ? d : d.max(floor);
                        })
                        .orElse(null);
            }
            if (figure != null) {
                anyFigure = true;
                sum = sum.add(LateCharge.withCharge(c, figure, sheet));
            }
        }
        return rateToday || anyFixed || anyFigure ? sum : null;
    }

    private static BigDecimal money(BigDecimal value) {
        return value.setScale(2, RoundingMode.UNNECESSARY);
    }

    private static String show(BigDecimal value) {
        return value.setScale(2, RoundingMode.UNNECESSARY).toPlainString();
    }
}
