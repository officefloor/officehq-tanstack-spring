package net.officefloor.hq.app.period;

import java.time.LocalDate;
import java.util.Objects;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.claim.ClaimRepository;
import net.officefloor.hq.app.history.HistoryService;
import net.officefloor.hq.app.person.PersonSnapshot;
import net.officefloor.hq.app.person.PersonSnapshotRepository;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Changes the sheet's today: records one SNAPSHOT line per person (in list order) with the
 * due-total as it stood on the day being left (preceded, while the score log is on, by one SCORE line per person with their score then) (kept on the person as a snapshot line), then sets it, then closes the periods the grace days have run out on
 * (see {@link PeriodService#autoClose}), then records the figures the change moved. A new today
 * releases every claim lock on the sheet: the editors opened before it no longer hold their claims.
 */
@Service
public class TodayService {

    private final SheetService sheets;
    private final PeriodService periods;
    private final RollupService rollup;
    private final ClaimRepository claims;
    private final HistoryService history;
    private final Audit audit;
    private final PersonSnapshotRepository snapshots;

    public TodayService(SheetService sheets, PeriodService periods, RollupService rollup, ClaimRepository claims,
                        HistoryService history, Audit audit, PersonSnapshotRepository snapshots) {
        this.snapshots = snapshots;
        this.audit = audit;
        this.history = history;
        this.claims = claims;
        this.sheets = sheets;
        this.periods = periods;
        this.rollup = rollup;
    }

    @Transactional
    public Sheet setToday(String id, String user, LocalDate today) {
        RollupService.Snapshot before = rollup.snapshot(id);
        boolean changed = !Objects.equals(sheets.today(id), today);
        if (changed) {
            // The changes made under the old today are done: keep the state they left (see HistoryService).
            history.recordEndOfToday(id);
            // One SNAPSHOT line per person, in list order, with the due-total of the day being left.
            // Each is kept on the person too, with the day being left (none before a today was first set).
            LocalDate leaving = sheets.today(id);
            String prefix = " sheet=" + id + " by=" + user.strip();
            // While the score log is on, one SCORE line per person first, in list order, with the score of the day being left.
            if (sheets.get(id).isScoreLog()) {
                for (RollupService.Figures f : before.people().values()) {
                    audit.recordOnCommit("SCORE" + prefix + " name=" + f.name() + " score=" + f.score());
                }
            }
            for (var e : before.people().entrySet()) {
                RollupService.Figures f = e.getValue();
                audit.recordOnCommit("SNAPSHOT" + prefix + " name=" + f.name() + " due-total=" + f.dueTotal());
                if (leaving != null) {
                    snapshots.save(new PersonSnapshot(id, e.getKey(), leaving, f.dueTotal()));
                }
            }
        }
        Sheet sheet = sheets.setTodayOnly(id, today);
        periods.autoClose(id, user);
        rollup.recordChanges(id, user, before);
        if (changed) {
            claims.unlockAll(id);
        }
        return sheet;
    }
}
