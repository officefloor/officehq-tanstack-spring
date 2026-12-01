package net.officefloor.hq.app.sheet;

import net.officefloor.hq.app.Audit;
import java.util.List;
import net.officefloor.hq.app.claim.ClaimRepository;
import net.officefloor.hq.app.person.PersonSnapshot;
import net.officefloor.hq.app.person.PersonSnapshotRepository;
import net.officefloor.hq.app.access.ActionRefusedException;
import net.officefloor.hq.app.access.Delegations;
import net.officefloor.hq.app.access.ViewerGuard;
import java.time.LocalDate;
import net.officefloor.hq.app.period.Period;
import net.officefloor.hq.app.period.PeriodRepository;
import net.officefloor.hq.app.period.PeriodService;
import org.springframework.context.annotation.Lazy;
import net.officefloor.hq.app.rollup.RollupService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SheetService {

    private final SheetRepository sheets;
    private final RollupService rollup;
    private final PeriodRepository periods;
    private final ClaimSequenceRepository sequences;

    private final ViewerGuard viewers;
    private final Delegations delegations;
    private final Audit audit;
    private final ClaimRepository claims;
    private final PersonSnapshotRepository snapshots;
    /** Lazy: the period service itself uses this one. */
    private final PeriodService periodService;
    /** Lazy: the permission matrix decides who may change the sheet's today. */
    private final net.officefloor.hq.app.access.AccessService access;

    public SheetService(SheetRepository sheets, RollupService rollup, PeriodRepository periods,
            ClaimSequenceRepository sequences, ViewerGuard viewers, Delegations delegations, Audit audit,
            @Lazy PeriodService periodService, ClaimRepository claims,
            PersonSnapshotRepository snapshots, @Lazy net.officefloor.hq.app.access.AccessService access) {
        this.access = access;
        this.snapshots = snapshots;
        this.claims = claims;
        this.delegations = delegations;
        this.audit = audit;
        this.periodService = periodService;
        this.viewers = viewers;
        this.sheets = sheets;
        this.periods = periods;
        this.sequences = sequences;
        this.rollup = rollup;
    }

    /** Load a sheet by id; an id never used before starts a new, empty sheet. */
    @Transactional
    public Sheet load(String id, String user) {
        return sheets.findById(id).orElseGet(() -> {
            try {
                return sheets.saveAndFlush(new Sheet(id, user));
            } catch (DataIntegrityViolationException raced) {
                return sheets.findById(id).orElseThrow(() -> raced);
            }
        });
    }

    /** The sheet as the transaction sees it. */
    @Transactional(readOnly = true)
    public Sheet find(String id) {
        return sheets.findById(id).orElseThrow(() -> new SheetNotFoundException(id));
    }

    /** The sheet's today: the date every date decision and default date on this sheet uses. */
    @Transactional(readOnly = true)
    public LocalDate today(String id) {
        return sheets.findById(id).map(Sheet::getToday)
                .orElseThrow(() -> new SheetNotFoundException(id));
    }

    /** The sheet's fiscal year start month (1 to 12). */
    @Transactional(readOnly = true)
    public int fiscalStartMonth(String id) {
        return sheets.findById(id).orElseThrow(() -> new SheetNotFoundException(id)).getFiscalStartMonth();
    }

    /** The sheet's pot; null when blank (none). */
    @Transactional(readOnly = true)
    public java.math.BigDecimal pot(String id) {
        return sheets.findById(id).orElseThrow(() -> new SheetNotFoundException(id)).getPot();
    }

    /** The default date of a new claim on the sheet: its entry date while set, else its today. */
    @Transactional(readOnly = true)
    public LocalDate claimDefaultDate(String id) {
        return sheets.findById(id).map(Sheet::claimDefaultDate)
                .orElseThrow(() -> new SheetNotFoundException(id));
    }

    /** The number the sheet's next bulk-settle batch would take. */
    @Transactional(readOnly = true)
    public int nextSettleBatch(String id) {
        return sheets.findById(id).map(s -> s.getLastSettleBatch() + 1)
                .orElseThrow(() -> new SheetNotFoundException(id));
    }

    /** Record (within the settling claim's transaction) that the batch settled a claim. */
    @Transactional
    public void recordSettleBatch(String id, int batch) {
        Sheet sheet = sheets.findForUpdate(id).orElseThrow(() -> new SheetNotFoundException(id));
        sheet.recordSettleBatch(batch);
        sheets.flush();
    }

    /** Give out the next number for a claim being opened, `claimDate` the date placing it in a period
     *  (its due-by): the sheet-wide number "FY<yyyy>-<n>", from 1 in the fiscal year the date falls in and
     *  shared across the sheet's tree, or while the sheet numbers by period, "<period name>-<n>"
     *  in the period the date falls in
     *  ("X-<n>" when in none). The sheet is locked so two at once never share one. */
    @Transactional
    public String nextClaimNumber(String id, LocalDate claimDate) {
        boolean byPeriod = sheets.findById(id).map(Sheet::numbersByPeriod)
                .orElseThrow(() -> new SheetNotFoundException(id));
        if (!byPeriod) {
            // lock the tree's sheets in one (id) order, so two sheets of a tree opening at once never deadlock
            for (String member : treeOf(id)) {
                sheets.findForUpdate(member);
            }
        }
        Sheet sheet = sheets.findForUpdate(id).orElseThrow(() -> new SheetNotFoundException(id));
        String number;
        if (sheet.numbersByPeriod()) {
            Period period = periods.findBySheetIdOrderByFromAsc(id).stream()
                    .filter(p -> p.contains(claimDate)).findFirst().orElse(null);
            Long periodId = period == null ? null : period.getId();
            ClaimSequence sequence = sequences.findBySheetIdAndPeriodId(id, periodId)
                    .orElseGet(() -> sequences.save(new ClaimSequence(id, periodId)));
            number = (period == null ? "X" : period.getName()) + "-" + sequence.next();
            sequences.flush();
        } else {
            // one sheet-wide sequence per fiscal year (of the claim's date, by this sheet's fiscal start
            // month) across the sheet's whole tree: the next after the last given anywhere in it
            int fy = claimDate.getMonthValue() >= sheet.getFiscalStartMonth()
                    ? claimDate.getYear() : claimDate.getYear() - 1;
            ClaimSequence own = sequences.findBySheetIdAndPeriodIdIsNullAndFiscalYear(id, fy)
                    .orElseGet(() -> sequences.save(ClaimSequence.fiscal(id, fy)));
            long last = own.getLastNumber();
            for (String other : treeOf(id)) {
                if (!other.equals(id)) {
                    last = Math.max(last, sequences.findBySheetIdAndPeriodIdIsNullAndFiscalYear(other, fy)
                            .map(ClaimSequence::getLastNumber).orElse(0L));
                }
            }
            own.setLastNumber(last + 1);
            sequences.flush();
            number = "FY" + fy + "-" + (last + 1);
        }
        sheets.flush();
        return number;
    }

    /** Every sheet of the sheet's tree that exists, by id: its topmost ancestor and every sheet below
     *  that (a loop of parents is not followed round). */
    private java.util.SortedSet<String> treeOf(String id) {
        java.util.Set<String> up = new java.util.HashSet<>(java.util.List.of(id));
        String root = id;
        for (String p = sheets.findById(id).map(Sheet::getParentId).orElse(null);
                p != null && sheets.existsById(p) && up.add(p);
                p = sheets.findById(p).map(Sheet::getParentId).orElse(null)) {
            root = p;
        }
        java.util.SortedSet<String> tree = new java.util.TreeSet<>(java.util.List.of(root));
        java.util.Deque<String> pending = new java.util.ArrayDeque<>(java.util.List.of(root));
        while (!pending.isEmpty()) {
            for (Sheet child : sheets.findByParentIdOrderByIdAsc(pending.pop())) {
                if (tree.add(child.getId())) {
                    pending.add(child.getId());
                }
            }
        }
        tree.add(id);
        return tree;
    }

    /** Whether the sheet exists and has `ancestorId` among its ancestors (a loop of parents is not
     *  followed round; a sheet is not its own descendant). */
    @Transactional(readOnly = true)
    public boolean isDescendant(String id, String ancestorId) {
        if (id.equals(ancestorId) || !sheets.existsById(id)) {
            return false;
        }
        java.util.Set<String> seen = new java.util.HashSet<>(java.util.List.of(id));
        for (String p = sheets.findById(id).map(Sheet::getParentId).orElse(null); p != null && seen.add(p);
                p = sheets.findById(p).map(Sheet::getParentId).orElse(null)) {
            if (p.equals(ancestorId)) {
                return true;
            }
        }
        return false;
    }

    /** Whether the sheet numbers claims by period now (its numbering from-date is on or before its today). */
    @Transactional(readOnly = true)
    public boolean numbersByPeriod(String id) {
        return sheets.findById(id).map(Sheet::numbersByPeriod)
                .orElseThrow(() -> new SheetNotFoundException(id));
    }

    /** The sheet's period numbering from-date; null when blank (off). */
    @Transactional(readOnly = true)
    public LocalDate periodNumberingFrom(String id) {
        return sheets.findById(id).map(Sheet::getPeriodNumberingFrom)
                .orElseThrow(() -> new SheetNotFoundException(id));
    }

    /** Change the sheet's today: (while the score log is on) a SCORE line per person (in list order) with their score on the
     *  day being left, then a SNAPSHOT line per person (kept as their snapshot line too) (in list order) with their due-total
     *  on the day being left, then the periods its grace days close and then the figures it moves. */
    @Transactional
    public Sheet setToday(String id, String user, LocalDate today) {
        viewers.requireEditor(id, user);
        Sheet sheet = sheets.findById(id).orElseThrow(() -> new SheetNotFoundException(id));
        if (!access.may(id, user.trim(), net.officefloor.hq.app.access.Action.today)) {
            throw new net.officefloor.hq.app.access.ActionRefusedException("Your role may not change the sheet's today");
        }
        RollupService.Snapshot before = rollup.capture(id);
        boolean changed = !today.equals(sheet.getToday());
        // while the score log is on: each person's score as it stood on the day being left
        List<RollupService.Score> scores = changed && sheet.isScoreLog() ? rollup.scores(id) : List.of();
        LocalDate left = sheet.getToday();
        sheet.setToday(today);
        sheets.flush();
        if (changed) {
            scores.forEach(s -> audit.change("SCORE", id, user, "name=" + s.name(), "score=" + s.score().toPlainString()));
            // taken once the day is left: a snapshot is not part of the sheet as it stood on that day
            before.people().forEach((personId, f) -> {
                String dueTotal = f.dueTotal() == null ? "n/a" : f.dueTotal().setScale(2).toPlainString();
                snapshots.save(new PersonSnapshot(id, personId, left, dueTotal));
                audit.change("SNAPSHOT", id, user, "name=" + f.name(), "due-total=" + dueTotal);
            });
            snapshots.flush();
            // a new today closes every claim editor held open on the sheet
            claims.releaseLocks(id);
        }
        periodService.autoClose(id, user, sheet.getGraceDays());
        rollup.record(id, user, before);
        return sheet;
    }

    /** Archive the sheet: a steward (or one acting as a steward by delegation) only, and only once; from then on every change is refused. */
    @Transactional
    public Sheet archive(String id, String user) {
        Sheet sheet = sheets.findForUpdate(id).orElseThrow(() -> new SheetNotFoundException(id));
        if (!delegations.isSteward(id, user) && delegations.actingFor(id, user) == null) {
            throw new ActionRefusedException("Only a steward may archive the sheet");
        }
        if (sheet.isArchived()) {
            throw new SheetArchivedException(id);
        }
        sheet.archive();
        sheets.flush();
        audit.change("SHEET_ARCHIVED", id, user);
        return sheet;
    }
}
