package net.officefloor.hq.app.role;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** The sheet's settings on who may do what: the role each user name has, and the clerk limit. */
@Service
public class RoleService {

    private final SheetRoleRepository roles;
    private final SheetRepository sheetRepository;
    private final SheetService sheets;
    private final Audit audit;
    private final RollupService rollup;

    public RoleService(SheetRoleRepository roles, SheetRepository sheetRepository, SheetService sheets, Audit audit,
            RollupService rollup) {
        this.rollup = rollup;
        this.roles = roles;
        this.sheetRepository = sheetRepository;
        this.sheets = sheets;
        this.audit = audit;
    }

    /** The roles given on the sheet, by user name. */
    @Transactional(readOnly = true)
    public List<SheetRole> list(String sheetId) {
        return roles.findBySheetIdOrderByUserNameAsc(sheetId);
    }

    /** The role a user has on the sheet: clerk unless given another. */
    @Transactional(readOnly = true)
    public Role roleOf(String sheetId, String userName) {
        return roles.findBySheetIdAndUserName(sheetId, userName).map(SheetRole::getRole).orElse(Role.CLERK);
    }

    /** The sheet's clerk limit, or null for no limit. */
    @Transactional(readOnly = true)
    public BigDecimal clerkLimit(String sheetId) {
        return sheetRepository.findById(sheetId).map(Sheet::getClerkLimit).orElse(null);
    }

    /** The sheet's floor: a claim's live due is at least it. */
    @Transactional(readOnly = true)
    public BigDecimal floor(String sheetId) {
        return rollup.floor(sheetId);
    }

    /** The sheet's terms in days: a claim's due-by is its date plus these. */
    @Transactional(readOnly = true)
    public int terms(String sheetId) {
        return sheetRepository.findById(sheetId).map(Sheet::getTerms).orElse(14);
    }

    /** The sheet's late percent (two decimals). */
    @Transactional(readOnly = true)
    public BigDecimal latePct(String sheetId) {
        return sheetRepository.findById(sheetId).map(Sheet::getLatePct).orElse(new BigDecimal("0.00"));
    }

    /** Set the sheet's late percent (two decimals): overdue claims' late charges move with it. */
    @Transactional
    public Sheet setLatePct(String sheetId, String user, BigDecimal latePct) {
        Sheet sheet = sheets.lock(sheetId, user);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        BigDecimal value = latePct.setScale(2, RoundingMode.UNNECESSARY);
        sheet.setLatePct(value);
        Sheet saved = sheetRepository.saveAndFlush(sheet);
        audit.recordOnCommit("SETTING_CHANGED sheet=" + sheetId + " by=" + user + " key=late-pct value="
                + value.toPlainString());
        rollup.recordChanges(sheetId, user, before);
        return saved;
    }

    /** The sheet's cap (two decimals), or null for no cap. */
    @Transactional(readOnly = true)
    public BigDecimal cap(String sheetId) {
        return sheetRepository.findById(sheetId).map(Sheet::getCap).orElse(null);
    }

    /** Set the sheet's cap (two decimals); null clears it. Due-totals above it are held to it, so
     *  the figures may move. */
    @Transactional
    public Sheet setCap(String sheetId, String user, BigDecimal cap) {
        Sheet sheet = sheets.lock(sheetId, user);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        BigDecimal value = cap == null ? null : cap.setScale(2, RoundingMode.UNNECESSARY);
        sheet.setCap(value);
        Sheet saved = sheetRepository.saveAndFlush(sheet);
        audit.recordOnCommit("SETTING_CHANGED sheet=" + sheetId + " by=" + user + " key=cap value="
                + (value == null ? "" : value.toPlainString()));
        rollup.recordChanges(sheetId, user, before);
        return saved;
    }

    /** The sheet's policy date as set, or null when blank (the sheet's today then applies). */
    @Transactional(readOnly = true)
    public LocalDate policyDate(String sheetId) {
        return sheetRepository.findById(sheetId).map(Sheet::getPolicyDate).orElse(null);
    }

    /** Set the sheet's policy date; null (blank) makes it the sheet's today. Live figures re-round
     *  by it, so the figures may move; settled and stated figures stay as they are. */
    @Transactional
    public Sheet setPolicyDate(String sheetId, String user, LocalDate policyDate) {
        Sheet sheet = sheets.lock(sheetId, user);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        sheet.setPolicyDate(policyDate);
        Sheet saved = sheetRepository.saveAndFlush(sheet);
        audit.recordOnCommit("SETTING_CHANGED sheet=" + sheetId + " by=" + user + " key=policy-date value="
                + (policyDate == null ? "" : policyDate.toString()));
        rollup.recordChanges(sheetId, user, before);
        return saved;
    }

    /** Give a user name a role on the sheet; a role that is not one is refused. */
    @Transactional
    public SheetRole setRole(String sheetId, String user, String userName, String roleCode) {
        Role role = Role.parse(roleCode)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "No such role"));
        sheets.lock(sheetId, user);
        SheetRole saved = roles.findBySheetIdAndUserName(sheetId, userName)
                .map(r -> {
                    r.setRole(role);
                    return r;
                })
                .orElseGet(() -> new SheetRole(sheetId, userName, role));
        saved = roles.saveAndFlush(saved);
        audit.recordOnCommit("ROLE_SET sheet=" + sheetId + " by=" + user + " user=" + userName + " role=" + role.code());
        return saved;
    }

    /** Set the sheet's clerk limit (two decimals); null clears it. */
    @Transactional
    public Sheet setClerkLimit(String sheetId, String user, BigDecimal limit) {
        Sheet sheet = sheets.lock(sheetId, user);
        BigDecimal value = limit == null ? null : limit.setScale(2, RoundingMode.UNNECESSARY);
        sheet.setClerkLimit(value);
        Sheet saved = sheetRepository.saveAndFlush(sheet);
        audit.recordOnCommit("SETTING_CHANGED sheet=" + sheetId + " by=" + user + " key=clerk-limit value="
                + (value == null ? "" : value.toPlainString()));
        return saved;
    }

    /** Set the sheet's floor (two decimals): live dues below it are raised to it, so the figures move. */
    @Transactional
    public Sheet setFloor(String sheetId, String user, BigDecimal floor) {
        Sheet sheet = sheets.lock(sheetId, user);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        BigDecimal value = floor.setScale(2, RoundingMode.UNNECESSARY);
        sheet.setFloor(value);
        Sheet saved = sheetRepository.saveAndFlush(sheet);
        audit.recordOnCommit("SETTING_CHANGED sheet=" + sheetId + " by=" + user + " key=floor value="
                + value.toPlainString());
        rollup.recordChanges(sheetId, user, before);
        return saved;
    }

    /** A grade's own terms in days, or null when the grade uses the sheet's terms. */
    @Transactional(readOnly = true)
    public Integer gradeTerms(String sheetId, String grade) {
        return sheetRepository.findById(sheetId).map(s -> s.getGradeTerms(grade)).orElse(null);
    }

    /** Set a grade's own terms in days; null (blank) makes the grade use the sheet's terms. A claim
     *  created from now on takes its due-by from them; existing claims keep theirs. */
    @Transactional
    public Sheet setGradeTerms(String sheetId, String user, String grade, Integer terms) {
        Sheet sheet = sheets.lock(sheetId, user);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        sheet.setGradeTerms(grade, terms);
        Sheet saved = sheetRepository.saveAndFlush(sheet);
        audit.recordOnCommit("SETTING_CHANGED sheet=" + sheetId + " by=" + user + " key=terms-" + grade + " value="
                + (terms == null ? "" : terms.toString()));
        rollup.recordChanges(sheetId, user, before);
        return saved;
    }

    /** Set the sheet's terms in days: a claim created from now on whose grade has no terms of its
     *  own takes its due-by from them; existing claims keep theirs. */
    @Transactional
    public Sheet setTerms(String sheetId, String user, int terms) {
        Sheet sheet = sheets.lock(sheetId, user);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        sheet.setTerms(terms);
        Sheet saved = sheetRepository.saveAndFlush(sheet);
        audit.recordOnCommit("SETTING_CHANGED sheet=" + sheetId + " by=" + user + " key=terms value=" + terms);
        rollup.recordChanges(sheetId, user, before);
        return saved;
    }

    /** The sheet's period-numbering from-date, or null when blank (off). */
    @Transactional(readOnly = true)
    public LocalDate periodNumberingFrom(String sheetId) {
        return sheetRepository.findById(sheetId).map(Sheet::getPeriodNumberingFrom).orElse(null);
    }

    /** Set the sheet's period-numbering from-date; null (blank) turns it off. Only claims opened
     *  later are numbered by it: numbers already given stay as they are. */
    @Transactional
    public Sheet setPeriodNumberingFrom(String sheetId, String user, LocalDate from) {
        Sheet sheet = sheets.lock(sheetId, user);
        sheet.setPeriodNumberingFrom(from);
        Sheet saved = sheetRepository.saveAndFlush(sheet);
        audit.recordOnCommit("SETTING_CHANGED sheet=" + sheetId + " by=" + user + " key=period-numbering-from value="
                + (from == null ? "" : from.toString()));
        return saved;
    }
}
