package net.officefloor.hq.app.rollup;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.claim.ClaimService;
import net.officefloor.hq.app.due.DueService;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonService;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Follows a change with the figures it moved: after the change's own audit lines, one
 * {@code ROLLUP person=<name> claimed=<claimed> due-total=<due-total> overdue-total=<overdue-total>}
 * line per person whose claimed, due-total or overdue-total changed (people by their place in the list, a new person counting as
 * changed), then {@code TOTALS claimed-total=<total> due-total=<total> overdue-total=<total>} when any sheet total
 * changed. A change that moves no figure adds nothing; a refused change writes nothing.
 *
 * <p>When the sheet has an alert threshold, those lines are followed by one
 * {@code ALERT name=<name> due-total=<due-total>} line per person (in list order) whose due-total
 * went from at or below the threshold (or no due-total) to above it. A person already above it
 * writes no further ALERT until they have been at or below it and cross it again.
 */
@Service
public class RollupService {

    /** A person's figures as shown. */
    private record Figures(String name, String claimed, String dueTotal, String overdueTotal) {
    }

    /** Everyone's figures (by person id, in list order) and the sheet's totals. */
    private record Snapshot(Map<Long, Figures> people, String claimedTotal, String dueTotal, String overdueTotal) {
    }

    private final SheetService sheets;
    private final PersonService people;
    private final ClaimService claims;
    private final DueService dues;
    private final Audit audit;
    private final SnapshotLineRepository snapshotLines;

    public RollupService(SheetService sheets, PersonService people, ClaimService claims, DueService dues,
            Audit audit, SnapshotLineRepository snapshotLines) {
        this.snapshotLines = snapshotLines;
        this.sheets = sheets;
        this.people = people;
        this.claims = claims;
        this.dues = dues;
        this.audit = audit;
    }

    /**
     * Runs a change to the sheet in one transaction, then records the figures it moved. The sheet is
     * locked first so the figures before and after belong to this change alone.
     */
    @Transactional
    public <T> T change(String sheet, String user, Supplier<T> change) {
        sheets.lock(sheet);
        Snapshot before = snapshot(sheet);
        T result = change.get();
        Snapshot after = snapshot(sheet);
        String by = " sheet=" + sheet + " by=" + user.strip();
        after.people().forEach((id, now) -> {
            Figures was = before.people().get(id);
            if (was == null || !was.claimed().equals(now.claimed()) || !was.dueTotal().equals(now.dueTotal())
                    || !was.overdueTotal().equals(now.overdueTotal())) {
                audit.recordOnCommit("ROLLUP" + by + " person=" + now.name() + " claimed=" + now.claimed()
                        + " due-total=" + now.dueTotal() + " overdue-total=" + now.overdueTotal());
            }
        });
        if (!Objects.equals(before.claimedTotal(), after.claimedTotal())
                || !Objects.equals(before.dueTotal(), after.dueTotal())
                || !Objects.equals(before.overdueTotal(), after.overdueTotal())) {
            audit.recordOnCommit("TOTALS" + by + " claimed-total=" + after.claimedTotal() + " due-total="
                    + after.dueTotal() + " overdue-total=" + after.overdueTotal());
        }
        BigDecimal threshold = sheets.alertThreshold(sheet);
        if (threshold != null) {
            after.people().forEach((id, now) -> {
                Figures was = before.people().get(id);
                if (above(now.dueTotal(), threshold) && (was == null || !above(was.dueTotal(), threshold))) {
                    audit.recordOnCommit("ALERT" + by + " name=" + now.name() + " due-total=" + now.dueTotal());
                }
            });
        }
        return result;
    }

    /** Whether a due-total as shown is above the threshold (no due-total never is). */
    private static boolean above(String dueTotal, BigDecimal threshold) {
        try {
            return new BigDecimal(dueTotal).compareTo(threshold) > 0;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    /**
     * Writes one {@code SNAPSHOT name=<name> due-total=<due-total>} line per person, in list order,
     * with the due-total as it stands now. Called within a change of the sheet's today, before the
     * change takes effect, so the lines carry the figures of the day being left. Each is also kept
     * as one of the person's snapshot lines, against the day being left.
     */
    @Transactional
    public void recordDueTotals(String sheet, String user) {
        String by = " sheet=" + sheet + " by=" + user.strip();
        java.time.LocalDate leaving = sheets.today(sheet);
        if (sheets.scoreLog(sheet)) {
            Map<Long, BigDecimal> scores = dues.dues(sheet).scores();
            for (Person p : people.list(sheet)) {
                audit.recordOnCommit("SCORE" + by + " name=" + p.getName() + " score="
                        + scores.getOrDefault(p.getId(), BigDecimal.ZERO).toPlainString());
            }
        }
        snapshot(sheet).people().forEach((id, f) -> {
            snapshotLines.save(new SnapshotLine(sheet, id, leaving, f.dueTotal()));
            audit.recordOnCommit("SNAPSHOT" + by + " name=" + f.name() + " due-total=" + f.dueTotal());
        });
        snapshotLines.flush();
    }

    /**
     * Writes the sheet's figures in full: one ROLLUP line for every person, in list order, then the
     * TOTALS line (a sheet that starts already holding people and claims, as a clone does).
     */
    @Transactional
    public void recordAll(String sheet, String user) {
        String by = " sheet=" + sheet + " by=" + user.strip();
        Snapshot now = snapshot(sheet);
        now.people().values().forEach(f -> audit.recordOnCommit("ROLLUP" + by + " person=" + f.name()
                + " claimed=" + f.claimed() + " due-total=" + f.dueTotal() + " overdue-total=" + f.overdueTotal()));
        audit.recordOnCommit("TOTALS" + by + " claimed-total=" + now.claimedTotal() + " due-total="
                + now.dueTotal() + " overdue-total=" + now.overdueTotal());
    }

    /** A person's name and due-total as shown now. */
    public record DueNow(Long id, String name, String dueTotal) {
    }

    /** Everyone's due-total as it stands now, in list order. */
    @Transactional(readOnly = true)
    public java.util.List<DueNow> dueTotalsNow(String sheet) {
        java.util.List<DueNow> out = new java.util.ArrayList<>();
        snapshot(sheet).people().forEach((id, f) -> out.add(new DueNow(id, f.name(), f.dueTotal())));
        return out;
    }

    private Snapshot snapshot(String sheet) {
        ClaimService.Summary claimed = claims.summary(sheet);
        DueService.Dues due = dues.dues(sheet);
        Map<Long, Figures> out = new LinkedHashMap<>();
        for (Person p : people.list(sheet)) {
            out.put(p.getId(), new Figures(p.getName(),
                    money(claimed.claimed().getOrDefault(p.getId(), BigDecimal.ZERO)),
                    due.people().get(p.getId()) == null ? "n/a" : money(due.people().get(p.getId())),
                    due.peopleOverdue().get(p.getId()) == null ? money(BigDecimal.ZERO)
                            : money(due.peopleOverdue().get(p.getId()).total())));
        }
        return new Snapshot(out, money(claimed.total()), money(due.total()),
                money(due.totalOverdue().total()));
    }

    private static String money(BigDecimal amount) {
        return amount.setScale(2).toPlainString();
    }
}
