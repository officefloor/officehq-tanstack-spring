package net.officefloor.hq.app.claims;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.people.Person;
import net.officefloor.hq.app.people.PersonRepository;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetRepository;
import org.springframework.stereotype.Component;

/**
 * The sheet's rollup figures — each person's claimed and due-total, and the sheet's claimed-total
 * and due-total — as the screen shows them. A change takes a {@link #snapshot} before it alters
 * anything and calls {@link #recordChanges} after its own audit lines: one ROLLUP line per person
 * whose figures moved (people in the order they were added; a new person counts as moved), then a
 * TOTALS line when the sheet's totals moved.
 */
@Component
public class Rollup {

    /** A person's figures as shown: claimed and due-total (n/a when null). */
    public record Figures(String name, String claimed, String dueTotal) {
        boolean sameAs(Figures other) {
            return other != null && claimed.equals(other.claimed) && dueTotal.equals(other.dueTotal);
        }
    }

    /** Every person's figures (by id, in the order they were added) and the sheet's totals. */
    public record Snapshot(Map<Long, Figures> people, String claimedTotal, String dueTotal) {
    }

    private final SheetRepository sheets;
    private final PersonRepository people;
    private final ClaimRepository claims;
    private final Dues dues;
    private final Audit audit;

    public Rollup(SheetRepository sheets, PersonRepository people, ClaimRepository claims, Dues dues,
            Audit audit) {
        this.sheets = sheets;
        this.people = people;
        this.claims = claims;
        this.dues = dues;
        this.audit = audit;
    }

    /** The sheet's figures now. */
    public Snapshot snapshot(String sheetId) {
        LocalDate today = sheets.findById(sheetId).map(Sheet::getToday).orElse(null);
        Map<Long, List<Claim>> byPerson = new LinkedHashMap<>();
        for (Claim claim : claims.findBySheetIdOrderByIdDesc(sheetId)) {
            byPerson.computeIfAbsent(claim.getPersonId(), id -> new ArrayList<>()).add(claim);
        }
        Map<Long, Figures> figures = new LinkedHashMap<>();
        BigDecimal claimedTotal = BigDecimal.ZERO.setScale(2);
        BigDecimal dueTotal = BigDecimal.ZERO.setScale(2);
        for (Person person : people.findBySheetIdOrderByIdAsc(sheetId)) {
            // a person's OPEN claims dated within one of their holds (and unbound) count in no live total
            List<Claim> theirs = byPerson.getOrDefault(person.getId(), List.<Claim>of()).stream()
                    .filter(claim -> claim.countsLive(person)).toList();
            BigDecimal claimed = BigDecimal.ZERO.setScale(2);
            for (Claim claim : theirs) {
                if (claim.counts()) {
                    claimed = claimed.add(claim.getAmount());
                }
            }
            BigDecimal due = today == null ? null : dues.total(sheetId, person, theirs, today);
            claimedTotal = claimedTotal.add(claimed);
            if (due != null) {
                dueTotal = dueTotal.add(due);
            }
            figures.put(person.getId(), new Figures(person.getName(), money(claimed), money(due)));
        }
        return new Snapshot(figures, money(claimedTotal), money(dueTotal));
    }

    /** Records (on commit) the figures that moved since {@code before}. */
    public void recordChanges(String sheetId, String user, Snapshot before) {
        Snapshot after = snapshot(sheetId);
        after.people().forEach((id, now) -> {
            if (!now.sameAs(before.people().get(id))) {
                audit.recordOnCommit("ROLLUP sheet=" + sheetId + " by=" + user
                        + " person=" + now.name()
                        + " claimed=" + now.claimed()
                        + " due-total=" + now.dueTotal());
            }
        });
        if (!after.claimedTotal().equals(before.claimedTotal()) || !after.dueTotal().equals(before.dueTotal())) {
            audit.recordOnCommit("TOTALS sheet=" + sheetId + " by=" + user
                    + " claimed-total=" + after.claimedTotal()
                    + " due-total=" + after.dueTotal());
        }
    }

    private static String money(BigDecimal value) {
        return value == null ? "n/a" : value.setScale(2).toPlainString();
    }
}
