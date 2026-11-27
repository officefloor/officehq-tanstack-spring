package net.officefloor.hq.app.sheet;

import java.time.Instant;
import java.time.LocalDate;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import net.officefloor.hq.app.history.SheetHistoryService;
import net.officefloor.hq.app.rollup.RollupService;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SheetService {

    private final SheetRepository sheets;
    private final RollupService rollup;
    private final org.springframework.context.ApplicationEventPublisher events;

    private final jakarta.persistence.EntityManager entityManager;
    private final SheetHistoryService history;
    private final SheetParentRepository parents;

    public SheetService(SheetRepository sheets, RollupService rollup,
            org.springframework.context.ApplicationEventPublisher events,
            jakarta.persistence.EntityManager entityManager, SheetHistoryService history,
            SheetParentRepository parents) {
        this.parents = parents;
        this.history = history;
        this.entityManager = entityManager;
        this.events = events;
        this.sheets = sheets;
        this.rollup = rollup;
    }

    /** Load a sheet by id; one never loaded before starts empty (and is created now). */
    @Transactional
    public Sheet load(String id, String user) {
        return sheets.findById(id).orElseGet(() -> {
            try {
                return sheets.saveAndFlush(new Sheet(id, user, Instant.now()));
            } catch (DataIntegrityViolationException raced) {
                // Another user created it at the same moment.
                return sheets.findById(id).orElseThrow(() -> raced);
            }
        });
    }

    /** The sheet's today; every date decision and default on the sheet reads it from here. */
    @Transactional(readOnly = true)
    public LocalDate today(String id) {
        return get(id).getToday();
    }

    /** The date a new claim takes when none is given: the sheet's entry date when set, else its today. */
    @Transactional(readOnly = true)
    public LocalDate entryDefault(String id) {
        return get(id).entryDefault();
    }

    @Transactional(readOnly = true)
    public Sheet get(String id) {
        return sheets.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such sheet"));
    }

    /**
     * Change the sheet's today; what follows a new today (the periods past their grace days closing)
     * happens before the rollup lines of the change. The sheet as it stands is kept first as the end of
     * the day it moves off (before the SNAPSHOT lines of leaving it) (see {@link SheetHistoryService}); while the score log is on,
     * the SCORE lines of the day being left come before the SNAPSHOT lines.
     */
    @Transactional
    public Sheet setToday(String id, LocalDate today, String user) {
        Sheet sheet = get(id);
        return rollup.tracking(id, user, () -> {
            if (!today.equals(sheet.getToday())) {
                // The day is kept as it stood before the snapshot lines of leaving it are written.
                history.endOfDay(sheet);
                if (sheet.isScoreLog()) {
                    rollup.auditScores(id, user);
                }
                rollup.auditSnapshot(id, user);
            }
            sheet.setToday(today);
            Sheet saved = sheets.saveAndFlush(sheet);
            events.publishEvent(new TodayChanged(id, user));
            return saved;
        });
    }

    /** Whether the sheet is archived (false for a sheet that does not exist). */
    @Transactional(readOnly = true)
    public boolean isArchived(String id) {
        return sheets.findById(id).map(Sheet::isArchived).orElse(false);
    }

    /** Archive the sheet; refused when it is archived already. */
    @Transactional
    public Sheet archive(String id, String user) {
        Sheet sheet = get(id);
        entityManager.lock(sheet, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
        entityManager.refresh(sheet);
        if (sheet.isArchived()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The sheet is archived");
        }
        sheet.archive();
        Sheet saved = sheets.saveAndFlush(sheet);
        events.publishEvent(new net.officefloor.hq.app.AuditEvent("SHEET_ARCHIVED", id, user.strip()));
        return saved;
    }

    /**
     * Give out the next claim number of the sheet's tree (its topmost ancestor and all that one's
     * descendants), which share one sequence: the number after the last given anywhere in the tree (1 for
     * the first). Runs in the caller's transaction, so a change that is refused and rolled back gives no
     * number out.
     */
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public long nextClaimNumber(String id) {
        java.util.SortedSet<String> tree = tree(id);
        if (sheets.lockClaimNumbers(tree) < 1 || sheets.findById(id).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No such sheet");
        }
        long next = sheets.lastClaimNumberOf(tree) + 1;
        sheets.setLastClaimNumber(id, next);
        return next;
    }

    /**
     * Give out the next claim number of the sheet's tree within a fiscal year ({@code FY<yyyy>}): the
     * tree shares one sequence per fiscal year, counting from 1 in each. Runs in the caller's
     * transaction, so a change that is refused and rolled back gives no number out.
     */
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public long nextFiscalClaimNumber(String id, String fiscalYear) {
        java.util.SortedSet<String> tree = tree(id);
        if (sheets.lockClaimNumbers(tree) < 1 || sheets.findById(id).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No such sheet");
        }
        long next = sheets.lastFiscalClaimNumberOf(tree, fiscalYear) + 1;
        sheets.setLastFiscalClaimNumber(id, fiscalYear, next);
        return next;
    }

    /** The sheets of the sheet's tree: its topmost ancestor and every descendant of that one. */
    private java.util.SortedSet<String> tree(String id) {
        String root = id;
        java.util.Set<String> seen = new java.util.HashSet<>(java.util.List.of(id));
        for (String up = parents.parentOf(root); up != null && seen.add(up); up = parents.parentOf(up)) {
            root = up;
        }
        java.util.SortedSet<String> tree = new java.util.TreeSet<>(parents.descendants(root));
        tree.add(root);
        tree.add(id);
        return tree;
    }

    /**
     * Give out the sheet's next settle batch number: 1 for the first bulk settle that settles a claim,
     * then 2, and so on. Runs in the caller's transaction, so a refused settle gives no number out.
     */
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public long nextSettleBatch(String id) {
        if (sheets.advanceSettleBatch(id) != 1) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No such sheet");
        }
        return sheets.lastSettleBatch(id);
    }

    /** The number of the sheet's last settle batch, or null when there has been none. */
    @Transactional(readOnly = true)
    public Long lastSettleBatch(String id) {
        Long last = sheets.lastSettleBatch(id);
        return last == null || last == 0 ? null : last;
    }
}
