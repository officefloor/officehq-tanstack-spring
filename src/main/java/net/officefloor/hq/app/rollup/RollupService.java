package net.officefloor.hq.app.rollup;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;
import net.officefloor.hq.app.AuditEvent;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimRepository;
import net.officefloor.hq.app.claim.ClaimStatus;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.rate.Rate;
import net.officefloor.hq.app.rate.RateRepository;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The sheet's figures as the screen shows them — each person's claimed and due-total, and the
 * sheet's claimed-total and due-total — and the ROLLUP / TOTALS audit lines that follow a change
 * that moves any of them.
 */
@Service
public class RollupService {

    /** One person's figures: claimed (two decimals) and due-total (two decimals or n/a). */
    public record Figures(String name, String claimed, String dueTotal) {
    }

    /** Every person's figures, in the order they were added, and the sheet's totals. */
    public record Snapshot(Map<Long, Figures> people, String claimedTotal, String dueTotal) {
    }

    private final PersonRepository people;
    private final ClaimRepository claims;
    private final RateRepository rates;
    private final SheetRepository sheets;
    private final ApplicationEventPublisher events;

    public RollupService(PersonRepository people, ClaimRepository claims, RateRepository rates,
            SheetRepository sheets, ApplicationEventPublisher events) {
        this.people = people;
        this.claims = claims;
        this.rates = rates;
        this.sheets = sheets;
        this.events = events;
    }

    /**
     * Run a change and follow its own audit lines with the rollup lines for whatever figures it
     * moved. Runs in the caller's transaction.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public <T> T tracking(String sheetId, String user, Supplier<T> change) {
        Snapshot before = snapshot(sheetId);
        T result = change.get();
        people.flush();
        audit(sheetId, user, before, snapshot(sheetId));
        return result;
    }

    /** The sheet's figures as the store holds them now. */
    @Transactional(readOnly = true)
    public Snapshot snapshot(String sheetId) {
        LocalDate today = sheets.findById(sheetId).map(Sheet::getToday).orElse(null);
        List<Claim> all = claims.findBySheetIdOrderByIdDesc(sheetId);
        Map<Long, Figures> figures = new LinkedHashMap<>();
        BigDecimal claimedTotal = zero();
        BigDecimal dueTotal = zero();
        for (Person p : people.findBySheetIdOrderByIdAsc(sheetId)) {
            BigDecimal claimed = zero();
            BigDecimal due = zero();
            boolean anyFixed = false;
            for (Claim c : all) {
                if (!c.getPersonId().equals(p.getId()) || !counts(p, c)) {
                    continue;
                }
                claimed = claimed.add(c.getAmount());
                BigDecimal figure = figure(sheetId, p, c);
                if (figure != null) {
                    due = due.add(figure);
                }
                if (c.getSettledDue() != null || (c.isStated() && c.getStatedDue() != null)) {
                    anyFixed = true;
                }
            }
            boolean rateToday = today != null && rates.findInForce(sheetId, p.getGrade(), today).isPresent();
            String dueText = !rateToday && !anyFixed ? "n/a" : due.setScale(2).toPlainString();
            if (!"n/a".equals(dueText)) {
                dueTotal = dueTotal.add(due);
            }
            claimedTotal = claimedTotal.add(claimed);
            figures.put(p.getId(), new Figures(p.getName(), claimed.setScale(2).toPlainString(), dueText));
        }
        return new Snapshot(figures, claimedTotal.setScale(2).toPlainString(), dueTotal.setScale(2).toPlainString());
    }

    /**
     * The due-total of the counting claims dated from..to (inclusive), as the period shows it: each
     * claim's figure added up, skipping those with none (n/a).
     */
    @Transactional(readOnly = true)
    public BigDecimal dueTotal(String sheetId, LocalDate from, LocalDate to) {
        List<Claim> all = claims.findBySheetIdOrderByIdDesc(sheetId);
        BigDecimal total = zero();
        for (Person p : people.findBySheetIdOrderByIdAsc(sheetId)) {
            for (Claim c : all) {
                if (!c.getPersonId().equals(p.getId()) || !counts(p, c)
                        || c.getDate().isBefore(from) || c.getDate().isAfter(to)) {
                    continue;
                }
                BigDecimal figure = figure(sheetId, p, c);
                if (figure != null) {
                    total = total.add(figure);
                }
            }
        }
        return total.setScale(2);
    }

    /** Publish a ROLLUP line per person whose figures moved, then TOTALS if the sheet's totals moved. */
    private void audit(String sheetId, String user, Snapshot before, Snapshot after) {
        String by = user.strip();
        after.people().forEach((id, now) -> {
            Figures then = before.people().get(id);
            if (then == null || !then.claimed().equals(now.claimed()) || !then.dueTotal().equals(now.dueTotal())) {
                events.publishEvent(new AuditEvent("ROLLUP", sheetId, by,
                        "person=" + now.name(), "claimed=" + now.claimed(), "due-total=" + now.dueTotal()));
            }
        });
        if (!Objects.equals(before.claimedTotal(), after.claimedTotal())
                || !Objects.equals(before.dueTotal(), after.dueTotal())) {
            events.publishEvent(new AuditEvent("TOTALS", sheetId, by,
                    "claimed-total=" + after.claimedTotal(), "due-total=" + after.dueTotal()));
        }
    }

    /** SETTLED claims count; OPEN ones count unless their person is on hold. */
    private static boolean counts(Person p, Claim c) {
        return c.getStatus() == ClaimStatus.SETTLED || (c.getStatus() == ClaimStatus.OPEN && !p.isHeld());
    }

    /** The figure a claim shows: its settled due, else its bound figure, else its live due (null: n/a). */
    private BigDecimal figure(String sheetId, Person person, Claim c) {
        if (c.getSettledDue() != null) {
            return c.getSettledDue();
        }
        if (c.isStated()) {
            return c.getStatedDue();
        }
        return liveDue(sheetId, person, c);
    }

    /**
     * A claim's live due: its amount at its person's grade rate in force on its date, but at least the
     * sheet's floor; null (n/a) when no rate is in force. Runs in the caller's transaction.
     */
    @Transactional(readOnly = true)
    public BigDecimal liveDue(String sheetId, Person person, Claim c) {
        BigDecimal floor = sheets.findById(sheetId).map(Sheet::getFloor).orElse(null);
        return rates.findInForce(sheetId, person.getGrade(), c.getDate())
                .map(Rate::getPct)
                .map(pct -> c.getAmount().multiply(pct).movePointLeft(2).setScale(2, RoundingMode.HALF_EVEN))
                .map(due -> floor != null && due.compareTo(floor) < 0 ? floor.setScale(2) : due)
                .orElse(null);
    }

    private static BigDecimal zero() {
        return BigDecimal.ZERO.setScale(2);
    }
}
