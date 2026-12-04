package net.officefloor.hq.app.sheet;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import net.officefloor.hq.app.rollup.RollupService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Loads sheets by id; a sheet never loaded before starts empty. Owns each sheet's "today". */
@Service
public class SheetService {

    private final SheetRepository sheets;
    private final RollupService rollup;

    public SheetService(SheetRepository sheets, RollupService rollup) {
        this.sheets = sheets;
        this.rollup = rollup;
    }

    /** The sheet with this id, created (empty) the first time the id is loaded. */
    @Transactional
    public Sheet load(String id, String user) {
        return sheets.findById(id).orElseGet(() -> create(id, user));
    }

    /**
     * The sheet's today. Every date decision and every default date on a sheet must come from
     * here, never from the real clock.
     */
    @Transactional
    public LocalDate today(String id, String user) {
        return load(id, user).getToday();
    }

    /** Change the sheet's today. */
    @Transactional
    public Sheet setToday(String id, String user, LocalDate today) {
        Sheet sheet = load(id, user);
        RollupService.Snapshot before = rollup.snapshot(id);
        sheet.setToday(today);
        Sheet saved = sheets.saveAndFlush(sheet);
        rollup.audit(id, user, before);
        return saved;
    }

    /** Change the sheet's clerk limit (null: no limit). */
    @Transactional
    public Sheet setClerkLimit(String id, String user, BigDecimal limit) {
        Sheet sheet = load(id, user);
        sheet.setClerkLimit(limit);
        return sheets.saveAndFlush(sheet);
    }

    /** Change the sheet's terms (days), auditing how the sheet's figures moved after {@code then} runs. */
    @Transactional
    public Sheet setTerms(String id, String user, int terms, Runnable then) {
        Sheet sheet = load(id, user);
        RollupService.Snapshot before = rollup.snapshot(id);
        sheet.setTerms(terms);
        Sheet saved = sheets.saveAndFlush(sheet);
        then.run();
        rollup.audit(id, user, before);
        return saved;
    }

    /** Set a grade's own terms (days); claims already made keep the due-by they were given. */
    @Transactional
    public Sheet setGradeTerms(String id, String user, String grade, int terms) {
        Sheet sheet = load(id, user);
        sheet.setGradeTerms(grade, terms);
        return sheets.saveAndFlush(sheet);
    }

    /** Change the sheet's late percent, auditing how the sheet's figures moved after {@code then} runs. */
    @Transactional
    public Sheet setLatePct(String id, String user, BigDecimal latePct, Runnable then) {
        Sheet sheet = load(id, user);
        RollupService.Snapshot before = rollup.snapshot(id);
        sheet.setLatePct(latePct);
        Sheet saved = sheets.saveAndFlush(sheet);
        then.run();
        rollup.audit(id, user, before);
        return saved;
    }

    /** Change the sheet's policy date (null: the sheet's today), auditing how the sheet's figures moved after {@code then} runs. */
    @Transactional
    public Sheet setPolicyDate(String id, String user, LocalDate policyDate, Runnable then) {
        Sheet sheet = load(id, user);
        RollupService.Snapshot before = rollup.snapshot(id);
        sheet.setPolicyDate(policyDate);
        Sheet saved = sheets.saveAndFlush(sheet);
        then.run();
        rollup.audit(id, user, before);
        return saved;
    }

    /** How a live figure rounds by this date (a claim's, or the corrected claim's): see {@link Sheet#roundingFor}. */
    @Transactional(readOnly = true)
    public RoundingMode rounding(String id, LocalDate roundDate) {
        return sheets.findById(id).map(s -> s.roundingFor(roundDate)).orElse(RoundingMode.HALF_EVEN);
    }

    /** A claim's figure (null: n/a) with its late charge on top, as of the sheet's today. */
    @Transactional
    public BigDecimal withLateCharge(String id, String user, BigDecimal figure, boolean open, LocalDate claimDate,
            LocalDate dueBy) {
        return load(id, user).withLateCharge(figure, open, claimDate, dueBy);
    }

    /** Change the sheet's cap (null: none), auditing how the sheet's figures moved after {@code then} runs. */
    @Transactional
    public Sheet setCap(String id, String user, BigDecimal cap, Runnable then) {
        Sheet sheet = load(id, user);
        RollupService.Snapshot before = rollup.snapshot(id);
        sheet.setCap(cap);
        Sheet saved = sheets.saveAndFlush(sheet);
        then.run();
        rollup.audit(id, user, before);
        return saved;
    }

    /** Change the sheet's floor, auditing how the sheet's figures moved after {@code then} runs. */
    @Transactional
    public Sheet setFloor(String id, String user, BigDecimal floor, Runnable then) {
        Sheet sheet = load(id, user);
        RollupService.Snapshot before = rollup.snapshot(id);
        sheet.setFloor(floor);
        Sheet saved = sheets.saveAndFlush(sheet);
        then.run();
        rollup.audit(id, user, before);
        return saved;
    }

    /** A live due raised to the sheet's floor (the default floor for a sheet not yet stored). */
    @Transactional(readOnly = true)
    public BigDecimal floored(String id, BigDecimal due) {
        return sheets.findById(id).map(s -> s.floored(due))
                .orElseGet(() -> due == null || due.compareTo(Sheet.DEFAULT_FLOOR) >= 0 ? due : Sheet.DEFAULT_FLOOR);
    }

    /**
     * The sheet's next claim number: 1 for the first, then 2, and so on. Taken under the sheet row's
     * lock, so two claims opened at the same moment get different numbers, and a number taken by a
     * change that is rolled back is handed out again (no gaps).
     */
    @Transactional
    public long nextClaimNumber(String id, String user) {
        load(id, user);
        sheets.advanceClaimNumber(id);
        return sheets.lastClaimNumber(id);
    }

    /** Change the sheet's period numbering from-date (null: off). */
    @Transactional
    public Sheet setPeriodNumberingFrom(String id, String user, LocalDate from) {
        Sheet sheet = load(id, user);
        sheet.setPeriodNumberingFrom(from);
        return sheets.saveAndFlush(sheet);
    }

    /** Lock the sheet's row until the transaction ends. */
    @Transactional
    public void lock(String id) {
        sheets.lockById(id);
    }

    private Sheet create(String id, String user) {
        try {
            // The only read of the real clock: a new sheet's today starts as the real date.
            return sheets.saveAndFlush(new Sheet(id, user, Instant.now(), LocalDate.now()));
        } catch (DataIntegrityViolationException raced) {
            // Another user loaded the same new id at the same moment: theirs is the sheet.
            return sheets.findById(id).orElseThrow(() -> raced);
        }
    }
}
