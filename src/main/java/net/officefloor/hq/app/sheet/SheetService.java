package net.officefloor.hq.app.sheet;

import java.math.BigDecimal;
import java.time.LocalDate;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.rollup.RollupService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SheetService {

    private final SheetRepository sheets;
    private final RollupService rollup;
    private final Audit audit;
    private final ClaimSequenceRepository sequences;

    public SheetService(SheetRepository sheets, RollupService rollup, Audit audit,
            ClaimSequenceRepository sequences) {
        this.sequences = sequences;
        this.audit = audit;
        this.rollup = rollup;
        this.sheets = sheets;
    }

    /** Load a sheet by id; an id never used before starts an empty sheet. */
    public Sheet load(String id) {
        return sheets.findById(id).orElseGet(() -> create(id));
    }

    /**
     * The sheet's today. Every date-dependent decision and every default date on a sheet comes from
     * here, never from the real clock.
     */
    public LocalDate today(String sheetId) {
        return load(sheetId).getToday();
    }

    /** Change the sheet's today. */
    @Transactional
    public Sheet setToday(String id, LocalDate today, String by) {
        Sheet sheet = load(id);
        RollupService.Snapshot before = rollup.snapshot(id);
        sheet.setToday(today);
        Sheet saved = sheets.saveAndFlush(sheet);
        rollup.report(id, by, before);
        return saved;
    }

    /** The sheet's clerk limit; none means no limit. */
    public BigDecimal clerkLimit(String sheetId) {
        return load(sheetId).getClerkLimit();
    }

    /** Change the sheet's clerk limit (none: no limit). */
    @Transactional
    public Sheet setClerkLimit(String id, BigDecimal limit, String by) {
        load(id);
        Sheet sheet = sheets.findForUpdate(id).orElseThrow();
        sheet.setClerkLimit(limit);
        Sheet saved = sheets.saveAndFlush(sheet);
        audit.change("SETTING_CHANGED", id, by, "key", "clerk-limit", "value",
                limit == null ? "" : limit.toPlainString());
        return saved;
    }

    /** Change the sheet's cap (none: no cap); due-totals (and so the figures) move with it. */
    @Transactional
    public Sheet setCap(String id, BigDecimal cap, String by) {
        load(id);
        Sheet sheet = sheets.findForUpdate(id).orElseThrow();
        RollupService.Snapshot before = rollup.snapshot(id);
        sheet.setCap(cap);
        Sheet saved = sheets.saveAndFlush(sheet);
        audit.change("SETTING_CHANGED", id, by, "key", "cap", "value", cap == null ? "" : cap.toPlainString());
        rollup.report(id, by, before);
        return saved;
    }

    /** The sheet's floor: a claim's live due is at least it. */
    public BigDecimal floor(String sheetId) {
        return load(sheetId).getFloor();
    }

    /** Change the sheet's floor; live dues (and so the figures) move with it. */
    @Transactional
    public Sheet setFloor(String id, BigDecimal floor, String by) {
        load(id);
        Sheet sheet = sheets.findForUpdate(id).orElseThrow();
        RollupService.Snapshot before = rollup.snapshot(id);
        sheet.setFloor(floor);
        Sheet saved = sheets.saveAndFlush(sheet);
        audit.change("SETTING_CHANGED", id, by, "key", "floor", "value", floor.toPlainString());
        rollup.report(id, by, before);
        return saved;
    }

    /** Change the sheet's terms (days): the terms of every grade without its own. A claim's due-by is fixed when it is created. */
    @Transactional
    public Sheet setTerms(String id, int terms, String by) {
        load(id);
        Sheet sheet = sheets.findForUpdate(id).orElseThrow();
        RollupService.Snapshot before = rollup.snapshot(id);
        sheet.setTerms(terms);
        Sheet saved = sheets.saveAndFlush(sheet);
        audit.change("SETTING_CHANGED", id, by, "key", "terms", "value", Integer.toString(terms));
        rollup.report(id, by, before);
        return saved;
    }

    /** Give a grade (A, B or C) its own terms (days), or none: the grade uses the sheet's terms. */
    @Transactional
    public Sheet setGradeTerms(String id, String grade, Integer terms, String by) {
        load(id);
        Sheet sheet = sheets.findForUpdate(id).orElseThrow();
        RollupService.Snapshot before = rollup.snapshot(id);
        sheet.setGradeTerms(grade, terms);
        Sheet saved = sheets.saveAndFlush(sheet);
        audit.change("SETTING_CHANGED", id, by, "key", "terms-" + grade, "value",
                terms == null ? "" : Integer.toString(terms));
        rollup.report(id, by, before);
        return saved;
    }

    /** The terms (days) for a grade on a sheet: the grade's own, else the sheet's. */
    @Transactional(readOnly = true)
    public int termsFor(String id, String grade) {
        return sheets.findById(id).map(s -> s.termsFor(grade)).orElse(14);
    }

    /** Change the sheet's late percent; late charges (and so the figures) move with it. */
    @Transactional
    public Sheet setLatePct(String id, BigDecimal latePct, String by) {
        load(id);
        Sheet sheet = sheets.findForUpdate(id).orElseThrow();
        RollupService.Snapshot before = rollup.snapshot(id);
        sheet.setLatePct(latePct);
        Sheet saved = sheets.saveAndFlush(sheet);
        audit.change("SETTING_CHANGED", id, by, "key", "late-pct", "value", latePct.toPlainString());
        rollup.report(id, by, before);
        return saved;
    }

    /** Change the sheet's policy date (none: the sheet's today); live figures' rounding moves with it. */
    @Transactional
    public Sheet setPolicyDate(String id, LocalDate policyDate, String by) {
        load(id);
        Sheet sheet = sheets.findForUpdate(id).orElseThrow();
        RollupService.Snapshot before = rollup.snapshot(id);
        sheet.setPolicyDate(policyDate);
        Sheet saved = sheets.saveAndFlush(sheet);
        audit.change("SETTING_CHANGED", id, by, "key", "policy-date", "value",
                policyDate == null ? "" : policyDate.toString());
        rollup.report(id, by, before);
        return saved;
    }

    /** Change the sheet's period numbering from-date (none: off). */
    @Transactional
    public Sheet setPeriodNumberingFrom(String id, LocalDate from, String by) {
        load(id);
        Sheet sheet = sheets.findForUpdate(id).orElseThrow();
        sheet.setPeriodNumberingFrom(from);
        Sheet saved = sheets.saveAndFlush(sheet);
        audit.change("SETTING_CHANGED", id, by, "key", "period-numbering-from", "value",
                from == null ? "" : from.toString());
        return saved;
    }

    /** Whether a claim opened now on this sheet is numbered within its period. */
    public boolean periodNumberingInForce(String sheetId) {
        return load(sheetId).periodNumberingInForce();
    }

    /**
     * Give out the next number of one of the sheet's per-period sequences (1, 2, ...), with no gaps and
     * never reused; the sheet row is locked until the caller's transaction ends.
     */
    @Transactional
    public long nextSequenceNumber(String id, String seqKey) {
        load(id);
        sheets.findForUpdate(id).orElseThrow();
        ClaimSequence seq = sequences.findById(new ClaimSequence.Key(id, seqKey))
                .orElseGet(() -> new ClaimSequence(id, seqKey));
        long number = seq.takeNext();
        sequences.saveAndFlush(seq);
        return number;
    }

    /**
     * Give out the next claim number on a sheet: 1, 2, ... with no gaps and never reused. The sheet
     * row is locked until the caller's transaction ends, so users opening claims at the same moment
     * each get their own number.
     */
    @Transactional
    public long nextClaimNumber(String id) {
        load(id);
        Sheet sheet = sheets.findForUpdate(id).orElseThrow();
        long number = sheet.takeNextClaimNumber();
        sheets.saveAndFlush(sheet);
        return number;
    }

    private Sheet create(String id) {
        try {
            return sheets.saveAndFlush(new Sheet(id));
        } catch (DataIntegrityViolationException raced) {
            // another user created it at the same moment
            return sheets.findById(id).orElseThrow(() -> raced);
        }
    }
}
