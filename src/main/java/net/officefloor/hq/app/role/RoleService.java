package net.officefloor.hq.app.role;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetRepository;
import net.officefloor.hq.app.sheet.SheetSetting;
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
    private final SheetPermissionRepository permissions;
    private final DelegationRepository delegationRepository;
    private final Delegations delegations;

    public RoleService(SheetRoleRepository roles, SheetRepository sheetRepository, SheetService sheets, Audit audit,
            RollupService rollup, SheetPermissionRepository permissions, DelegationRepository delegationRepository,
            Delegations delegations) {
        this.delegationRepository = delegationRepository;
        this.delegations = delegations;
        this.permissions = permissions;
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

    /** The role a user acts in on the sheet: steward while a delegation to them covers the sheet's
     *  today, else their own role (clerk unless given another). */
    @Transactional(readOnly = true)
    public Role roleOf(String sheetId, String userName) {
        Role own = delegations.ownRole(sheetId, userName);
        return own != Role.STEWARD && delegations.actingFor(sheetId, userName).isPresent() ? Role.STEWARD : own;
    }

    /** The delegations given on the sheet, in the order given. */
    @Transactional(readOnly = true)
    public List<Delegation> delegations(String sheetId) {
        return delegationRepository.findBySheetIdOrderByIdAsc(sheetId);
    }

    /** Delegate the steward role to a user name from a date (blank: the sheet's today) to a date
     *  (blank: the from-date), inclusive. Only a steward in their own right may delegate; a to-date
     *  before the from-date is refused. */
    @Transactional
    public Delegation delegate(String sheetId, String user, String userName, LocalDate from, LocalDate to) {
        Sheet sheet = sheets.lock(sheetId, user);
        if (delegations.ownRole(sheetId, user) != Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only a steward may delegate");
        }
        LocalDate start = from != null ? from : sheet.getToday();
        LocalDate end = to != null ? to : start;
        if (end.isBefore(start)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The to-date is before the from-date");
        }
        Delegation saved = delegationRepository.saveAndFlush(new Delegation(sheetId, userName, user, start, end));
        audit.recordOnCommit("DELEGATED sheet=" + sheetId + " by=" + user + " user=" + userName + " from=" + start
                + " to=" + end);
        return saved;
    }

    /** Every dated setting value recorded on the sheet. */
    @Transactional(readOnly = true)
    public List<SheetSetting> dated(String sheetId) {
        return sheetRepository.findById(sheetId).map(s -> List.copyOf(s.getSettings())).orElse(List.of());
    }

    /** The sheet's current policy version's number (0 before any). */
    @Transactional(readOnly = true)
    public int policyVersion(String sheetId) {
        return sheetRepository.findById(sheetId).map(Sheet::policyVersion).orElse(0);
    }

    /** Each of the sheet's policy versions' from-dates, in number order (null: counts always). */
    @Transactional(readOnly = true)
    public List<LocalDate> policyVersions(String sheetId) {
        return sheetRepository.findById(sheetId).map(Sheet::policyVersionFromDates)
                .orElse(List.of());
    }

    /** The sheet's clerk limit in force on its today, or null for no limit. */
    @Transactional(readOnly = true)
    public BigDecimal clerkLimit(String sheetId) {
        return sheetRepository.findById(sheetId).map(Sheet::getClerkLimit).orElse(null);
    }

    /** The clerk limit in force on a day (a claim's date) for a person of a grade: the grade's own
     *  when one is set, else the sheet's; null for no limit. */
    @Transactional(readOnly = true)
    public BigDecimal clerkLimit(String sheetId, String grade, LocalDate day) {
        return sheetRepository.findById(sheetId).map(s -> s.clerkLimitFor(grade, day)).orElse(null);
    }

    /** The clerk limit in force on the sheet's today for a person of a grade: the grade's own when
     *  one is set, else the sheet's; null for no limit. */
    @Transactional(readOnly = true)
    public BigDecimal clerkLimit(String sheetId, String grade) {
        return sheetRepository.findById(sheetId).map(s -> s.clerkLimitFor(grade)).orElse(null);
    }

    /** A grade's own clerk limit (two decimals) in force on the sheet's today, or null for none. */
    @Transactional(readOnly = true)
    public BigDecimal gradeClerkLimit(String sheetId, String grade) {
        return sheetRepository.findById(sheetId).map(s -> s.gradeClerkLimitOn(grade, s.getToday())).orElse(null);
    }

    /** Record a grade's clerk limit (two decimals) from a date; null (blank) is none, and its
     *  people's claims then use the sheet's limit. */
    @Transactional
    public Sheet setGradeClerkLimit(String sheetId, String user, String grade, BigDecimal limit, LocalDate from) {
        BigDecimal value = limit == null ? null : limit.setScale(2, RoundingMode.UNNECESSARY);
        return setDated(sheetId, user, Sheet.CLERK_LIMIT + "-" + grade, value,
                value == null ? "" : value.toPlainString(), from);
    }

    /** The sheet's floor in force on its today. */
    @Transactional(readOnly = true)
    public BigDecimal floor(String sheetId) {
        return sheetRepository.findById(sheetId).map(s -> s.floorOn(s.getToday())).orElse(Sheet.START_FLOOR);
    }

    /** The sheet's terms in days in force on its today. */
    @Transactional(readOnly = true)
    public int terms(String sheetId) {
        return sheetRepository.findById(sheetId).map(s -> s.termsOn(s.getToday())).orElse(Sheet.START_TERMS);
    }

    /** The sheet's late percent (two decimals) in force on its today. */
    @Transactional(readOnly = true)
    public BigDecimal latePct(String sheetId) {
        return sheetRepository.findById(sheetId).map(s -> s.latePctOn(s.getToday())).orElse(Sheet.START_LATE_PCT);
    }

    /** Record the sheet's late percent (two decimals) from a date: overdue claims' late charges move with it. */
    @Transactional
    public Sheet setLatePct(String sheetId, String user, BigDecimal latePct, LocalDate from) {
        return setDated(sheetId, user, Sheet.LATE_PCT, latePct.setScale(2, RoundingMode.UNNECESSARY),
                latePct.setScale(2, RoundingMode.UNNECESSARY).toPlainString(), from);
    }

    /** The sheet's cap (two decimals) in force on its today, or null for no cap. */
    @Transactional(readOnly = true)
    public BigDecimal cap(String sheetId) {
        return sheetRepository.findById(sheetId).map(Sheet::getCap).orElse(null);
    }

    /** Record the sheet's cap (two decimals) from a date; null is no cap. Due-totals above the cap
     *  in force on the sheet's today are held to it, so the figures may move. */
    @Transactional
    public Sheet setCap(String sheetId, String user, BigDecimal cap, LocalDate from) {
        BigDecimal value = cap == null ? null : cap.setScale(2, RoundingMode.UNNECESSARY);
        return setDated(sheetId, user, Sheet.CAP, value, value == null ? "" : value.toPlainString(), from);
    }

    /** The sheet's proof threshold (two decimals) in force on its today, or null for none. */
    @Transactional(readOnly = true)
    public BigDecimal proofThreshold(String sheetId) {
        return sheetRepository.findById(sheetId).map(Sheet::getProofThreshold).orElse(null);
    }

    /** Record the sheet's proof threshold (two decimals) from a date; null is none. A claim whose
     *  due is above the threshold in force on its date cannot be settled or approved without a proof. */
    @Transactional
    public Sheet setProofThreshold(String sheetId, String user, BigDecimal threshold, LocalDate from) {
        BigDecimal value = threshold == null ? null : threshold.setScale(2, RoundingMode.UNNECESSARY);
        return setDated(sheetId, user, Sheet.PROOF_THRESHOLD, value, value == null ? "" : value.toPlainString(), from);
    }

    /** A grade's proof threshold (two decimals) in force on the sheet's today, or null for none. */
    @Transactional(readOnly = true)
    public BigDecimal gradeProofThreshold(String sheetId, String grade) {
        return sheetRepository.findById(sheetId).map(s -> s.gradeProofThresholdOn(grade, s.getToday())).orElse(null);
    }

    /** Record a grade's proof threshold (two decimals) from a date; null (blank) is none, and its
     *  claims then use the sheet's threshold. */
    @Transactional
    public Sheet setGradeProofThreshold(String sheetId, String user, String grade, BigDecimal threshold, LocalDate from) {
        BigDecimal value = threshold == null ? null : threshold.setScale(2, RoundingMode.UNNECESSARY);
        return setDated(sheetId, user, Sheet.PROOF_THRESHOLD + "-" + grade, value,
                value == null ? "" : value.toPlainString(), from);
    }

    /** The sheet's note threshold (two decimals) in force on its today, or null for none. */
    @Transactional(readOnly = true)
    public BigDecimal noteThreshold(String sheetId) {
        return sheetRepository.findById(sheetId).map(Sheet::getNoteThreshold).orElse(null);
    }

    /** Record the sheet's note threshold (two decimals) from a date; null is none. A claim whose
     *  due is above the threshold in force on its date cannot be opened with an empty note. */
    @Transactional
    public Sheet setNoteThreshold(String sheetId, String user, BigDecimal threshold, LocalDate from) {
        BigDecimal value = threshold == null ? null : threshold.setScale(2, RoundingMode.UNNECESSARY);
        return setDated(sheetId, user, Sheet.NOTE_THRESHOLD, value, value == null ? "" : value.toPlainString(), from);
    }

    /** The sheet's review threshold (two decimals) in force on its today, or null for none. */
    @Transactional(readOnly = true)
    public BigDecimal reviewThreshold(String sheetId) {
        return sheetRepository.findById(sheetId).map(Sheet::getReviewThreshold).orElse(null);
    }

    /** Record the sheet's review threshold (two decimals) from a date; null is none. A claim whose
     *  due is above the threshold in force on its date goes to REVIEW when opened instead of OPEN. */
    @Transactional
    public Sheet setReviewThreshold(String sheetId, String user, BigDecimal threshold, LocalDate from) {
        BigDecimal value = threshold == null ? null : threshold.setScale(2, RoundingMode.UNNECESSARY);
        return setDated(sheetId, user, Sheet.REVIEW_THRESHOLD, value, value == null ? "" : value.toPlainString(), from);
    }

    /** The sheet's rounding mode in force on its today, or null for none. */
    @Transactional(readOnly = true)
    public Sheet.Rounding rounding(String sheetId) {
        return sheetRepository.findById(sheetId).map(s -> s.roundingModeOn(s.getToday())).orElse(null);
    }

    /** Record the sheet's rounding mode from a date; null (blank) is none, and claims dated then
     *  round by the policy date. Live figures may move with it. */
    @Transactional
    public Sheet setRounding(String sheetId, String user, Sheet.Rounding rounding, LocalDate from) {
        return setDated(sheetId, user, Sheet.ROUNDING, rounding == null ? null : rounding.code(),
                rounding == null ? "" : rounding.shown(), from);
    }

    /**
     * Record a dated setting's value from a date (blank: the sheet's today), replacing a value
     * already recorded from that date, and audit it (with {@code from=} when one was given). The
     * figures may move with it.
     */
    private Sheet setDated(String sheetId, String user, String key, BigDecimal value, String shown, LocalDate from) {
        Sheet sheet = sheets.lock(sheetId, user);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        sheet.record(key, from != null ? from : sheet.getToday(), value);
        sheet.versionPolicy(key, from != null ? from : sheet.getToday(), shown);
        Sheet saved = sheetRepository.saveAndFlush(sheet);
        audit.recordOnCommit("SETTING_CHANGED sheet=" + sheetId + " by=" + user + " key=" + key + " value=" + shown
                + (from != null ? " from=" + from : ""));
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

    /** Record the sheet's clerk limit (two decimals) from a date; null is no limit. */
    @Transactional
    public Sheet setClerkLimit(String sheetId, String user, BigDecimal limit, LocalDate from) {
        BigDecimal value = limit == null ? null : limit.setScale(2, RoundingMode.UNNECESSARY);
        return setDated(sheetId, user, Sheet.CLERK_LIMIT, value, value == null ? "" : value.toPlainString(), from);
    }

    /** Record the sheet's floor (two decimals) from a date: live dues of claims dated on or after
     *  it (until a later from-date) are raised to it, so the figures move. */
    @Transactional
    public Sheet setFloor(String sheetId, String user, BigDecimal floor, LocalDate from) {
        BigDecimal value = floor.setScale(2, RoundingMode.UNNECESSARY);
        return setDated(sheetId, user, Sheet.FLOOR, value, value.toPlainString(), from);
    }

    /** A grade's own terms in days in force on the sheet's today, or null when the grade uses the
     *  sheet's terms. */
    @Transactional(readOnly = true)
    public Integer gradeTerms(String sheetId, String grade) {
        return sheetRepository.findById(sheetId).map(s -> s.gradeTermsOn(grade, s.getToday())).orElse(null);
    }

    /** Record a grade's own terms in days from a date; null (blank) makes the grade use the sheet's
     *  terms. A claim created from now on takes its due-by from the terms in force on its date;
     *  existing claims keep theirs. */
    @Transactional
    public Sheet setGradeTerms(String sheetId, String user, String grade, Integer terms, LocalDate from) {
        return setDated(sheetId, user, Sheet.TERMS + "-" + grade, terms == null ? null : BigDecimal.valueOf(terms),
                terms == null ? "" : terms.toString(), from);
    }

    /** A grade's grace days in force on the sheet's today, or null for none. */
    @Transactional(readOnly = true)
    public Integer gradeGrace(String sheetId, String grade) {
        return sheetRepository.findById(sheetId).map(s -> s.gradeGraceOn(grade, s.getToday())).orElse(null);
    }

    /** Record a grade's grace days from a date; null (blank) is none. A claim whose person's grade on
     *  its date has grace in force on that date is overdue only once its due-by plus the grace is
     *  past, and its late charge counts from there; the figures may move. */
    @Transactional
    public Sheet setGradeGrace(String sheetId, String user, String grade, Integer days, LocalDate from) {
        return setDated(sheetId, user, Sheet.GRACE + "-" + grade, days == null ? null : BigDecimal.valueOf(days),
                days == null ? "" : days.toString(), from);
    }

    /** Record the sheet's terms in days from a date: a claim created from now on whose grade has no
     *  terms of its own takes its due-by from the terms in force on its date; existing claims keep theirs. */
    @Transactional
    public Sheet setTerms(String sheetId, String user, int terms, LocalDate from) {
        return setDated(sheetId, user, Sheet.TERMS, BigDecimal.valueOf(terms), Integer.toString(terms), from);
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

    /** The sheet's entry date, or null when blank (off). */
    @Transactional(readOnly = true)
    public LocalDate entryDate(String sheetId) {
        return sheetRepository.findById(sheetId).map(Sheet::getEntryDate).orElse(null);
    }

    /** Set the sheet's entry date; null (blank) turns it off, and new claims take the sheet's today
     *  again. Claims already added keep their dates. */
    @Transactional
    public Sheet setEntryDate(String sheetId, String user, LocalDate date) {
        Sheet sheet = sheets.lock(sheetId, user);
        sheet.setEntryDate(date);
        Sheet saved = sheetRepository.saveAndFlush(sheet);
        audit.recordOnCommit("SETTING_CHANGED sheet=" + sheetId + " by=" + user + " key=entry-date value="
                + (date == null ? "" : date.toString()));
        return saved;
    }

    /** The sheet's review SLA in days, or null when blank (none). */
    @Transactional(readOnly = true)
    public Integer reviewSla(String sheetId) {
        return sheetRepository.findById(sheetId).map(Sheet::getReviewSla).orElse(null);
    }

    /** Set the sheet's review SLA; null (blank) is none. */
    @Transactional
    public Sheet setReviewSla(String sheetId, String user, Integer days) {
        Sheet sheet = sheets.lock(sheetId, user);
        sheet.setReviewSla(days);
        Sheet saved = sheetRepository.saveAndFlush(sheet);
        audit.recordOnCommit("SETTING_CHANGED sheet=" + sheetId + " by=" + user + " key=review-sla value="
                + (days == null ? "" : days.toString()));
        return saved;
    }

    /** The sheet's pending SLA in days, or null when blank (none). */
    @Transactional(readOnly = true)
    public Integer pendingSla(String sheetId) {
        return sheetRepository.findById(sheetId).map(Sheet::getPendingSla).orElse(null);
    }

    /** Set the sheet's pending SLA; null (blank) is none. */
    @Transactional
    public Sheet setPendingSla(String sheetId, String user, Integer days) {
        Sheet sheet = sheets.lock(sheetId, user);
        sheet.setPendingSla(days);
        Sheet saved = sheetRepository.saveAndFlush(sheet);
        audit.recordOnCommit("SETTING_CHANGED sheet=" + sheetId + " by=" + user + " key=pending-sla value="
                + (days == null ? "" : days.toString()));
        return saved;
    }

    /** The most OPEN or PENDING claims a person may hold at once, or null when blank (none). */
    @Transactional(readOnly = true)
    public Integer maxOpen(String sheetId) {
        return sheetRepository.findById(sheetId).map(Sheet::getMaxOpen).orElse(null);
    }

    /** Set the sheet's maximum of open claims per person; null (blank) is none. */
    @Transactional
    public Sheet setMaxOpen(String sheetId, String user, Integer max) {
        Sheet sheet = sheets.lock(sheetId, user);
        sheet.setMaxOpen(max);
        Sheet saved = sheetRepository.saveAndFlush(sheet);
        audit.recordOnCommit("SETTING_CHANGED sheet=" + sheetId + " by=" + user + " key=max-open value="
                + (max == null ? "" : max.toString()));
        return saved;
    }

    /** The sheet's mid score threshold, or null when blank. */
    @Transactional(readOnly = true)
    public Integer scoreMid(String sheetId) {
        return sheetRepository.findById(sheetId).map(Sheet::getScoreMid).orElse(null);
    }

    /** The sheet's high score threshold, or null when blank. */
    @Transactional(readOnly = true)
    public Integer scoreHigh(String sheetId) {
        return sheetRepository.findById(sheetId).map(Sheet::getScoreHigh).orElse(null);
    }

    /** Set the sheet's mid score threshold; null (blank) is none. */
    @Transactional
    public Sheet setScoreMid(String sheetId, String user, Integer value) {
        Sheet sheet = sheets.lock(sheetId, user);
        sheet.setScoreMid(value);
        Sheet saved = sheetRepository.saveAndFlush(sheet);
        audit.recordOnCommit("SETTING_CHANGED sheet=" + sheetId + " by=" + user + " key=score-mid value="
                + (value == null ? "" : value.toString()));
        return saved;
    }

    /** Whether the sheet's score log switch is on. */
    @Transactional(readOnly = true)
    public boolean scoreLog(String sheetId) {
        return sheetRepository.findById(sheetId).map(Sheet::isScoreLog).orElse(false);
    }

    /** Turn the sheet's score log switch on or off (blank). */
    @Transactional
    public Sheet setScoreLog(String sheetId, String user, boolean on) {
        Sheet sheet = sheets.lock(sheetId, user);
        sheet.setScoreLog(on);
        Sheet saved = sheetRepository.saveAndFlush(sheet);
        audit.recordOnCommit("SETTING_CHANGED sheet=" + sheetId + " by=" + user + " key=score-log value="
                + (on ? "on" : ""));
        return saved;
    }

    /** Set the sheet's high score threshold; null (blank) is none. */
    @Transactional
    public Sheet setScoreHigh(String sheetId, String user, Integer value) {
        Sheet sheet = sheets.lock(sheetId, user);
        sheet.setScoreHigh(value);
        Sheet saved = sheetRepository.saveAndFlush(sheet);
        audit.recordOnCommit("SETTING_CHANGED sheet=" + sheetId + " by=" + user + " key=score-high value="
                + (value == null ? "" : value.toString()));
        return saved;
    }

    /** The sheet's escalation gap in days, or null when blank (off). */
    @Transactional(readOnly = true)
    public Integer escalateAfter(String sheetId) {
        return sheetRepository.findById(sheetId).map(Sheet::getEscalateAfter).orElse(null);
    }

    /** Set the sheet's escalation gap; null (blank) turns escalation off. */
    @Transactional
    public Sheet setEscalateAfter(String sheetId, String user, Integer days) {
        Sheet sheet = sheets.lock(sheetId, user);
        sheet.setEscalateAfter(days);
        Sheet saved = sheetRepository.saveAndFlush(sheet);
        audit.recordOnCommit("SETTING_CHANGED sheet=" + sheetId + " by=" + user + " key=escalate-after value="
                + (days == null ? "" : days.toString()));
        return saved;
    }

    /** The sheet's grace days, or null when blank (off). */
    @Transactional(readOnly = true)
    public Integer graceDays(String sheetId) {
        return sheetRepository.findById(sheetId).map(Sheet::getGraceDays).orElse(null);
    }

    /** Set the sheet's grace days; null (blank) turns auto close off. Periods are only closed by it
     *  when the sheet's today next changes. */
    @Transactional
    public Sheet setGraceDays(String sheetId, String user, Integer days) {
        Sheet sheet = sheets.lock(sheetId, user);
        sheet.setGraceDays(days);
        Sheet saved = sheetRepository.saveAndFlush(sheet);
        audit.recordOnCommit("SETTING_CHANGED sheet=" + sheetId + " by=" + user + " key=grace-days value="
                + (days == null ? "" : days.toString()));
        return saved;
    }

    /** The sheet's fiscal year start month, 1 to 12 (1 unless set). */
    @Transactional(readOnly = true)
    public int fiscalStartMonth(String sheetId) {
        return sheetRepository.findById(sheetId).map(Sheet::getFiscalStartMonth).orElse(1);
    }

    /** Set the sheet's fiscal year start month (1 to 12). Not dated. */
    @Transactional
    public Sheet setFiscalStartMonth(String sheetId, String user, int month) {
        if (month < 1 || month > 12) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The fiscal start month is 1 to 12");
        }
        Sheet sheet = sheets.lock(sheetId, user);
        sheet.setFiscalStartMonth(month);
        Sheet saved = sheetRepository.saveAndFlush(sheet);
        audit.recordOnCommit("SETTING_CHANGED sheet=" + sheetId + " by=" + user + " key=fiscal-start-month value="
                + month);
        return saved;
    }

    /** The sheet's pot, or null when blank (none). */
    @Transactional(readOnly = true)
    public BigDecimal pot(String sheetId) {
        return sheetRepository.findById(sheetId).map(Sheet::getPot).orElse(null);
    }

    /** Set the sheet's pot (two decimals); null (blank) is none. Not dated. */
    @Transactional
    public Sheet setPot(String sheetId, String user, BigDecimal pot) {
        Sheet sheet = sheets.lock(sheetId, user);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        BigDecimal value = pot == null ? null : pot.setScale(2, RoundingMode.UNNECESSARY);
        sheet.setPot(value);
        Sheet saved = sheetRepository.saveAndFlush(sheet);
        audit.recordOnCommit("SETTING_CHANGED sheet=" + sheetId + " by=" + user + " key=pot value="
                + (value == null ? "" : value.toPlainString()));
        // The cuts move with the pot, and each person's due-total is held to the cap less their cut total.
        rollup.recordChanges(sheetId, user, before);
        return saved;
    }

    /** The sheet's alert threshold, or null when blank (off). */
    @Transactional(readOnly = true)
    public BigDecimal alertThreshold(String sheetId) {
        return sheetRepository.findById(sheetId).map(Sheet::getAlertThreshold).orElse(null);
    }

    /** Set the sheet's alert threshold (two decimals); null (blank) is off. Not dated. */
    @Transactional
    public Sheet setAlertThreshold(String sheetId, String user, BigDecimal threshold) {
        Sheet sheet = sheets.lock(sheetId, user);
        BigDecimal value = threshold == null ? null : threshold.setScale(2, RoundingMode.UNNECESSARY);
        sheet.setAlertThreshold(value);
        Sheet saved = sheetRepository.saveAndFlush(sheet);
        audit.recordOnCommit("SETTING_CHANGED sheet=" + sheetId + " by=" + user + " key=alert-threshold value="
                + (value == null ? "" : value.toPlainString()));
        return saved;
    }

    /** The sheet's proof kinds (comma separated), or null when none. */
    @Transactional(readOnly = true)
    public String proofKinds(String sheetId) {
        return sheetRepository.findById(sheetId).map(Sheet::getProofKinds).orElse(null);
    }

    /** Set the sheet's proof kinds: a comma separated list of receipt and photo; null (blank) is
     *  none. Not dated. An unknown kind is refused. */
    @Transactional
    public Sheet setProofKinds(String sheetId, String user, String kindsText) {
        java.util.List<String> kinds = new ArrayList<>();
        if (kindsText != null) {
            for (String part : kindsText.split(",", -1)) {
                String kind = part.trim();
                if (kind.isEmpty()) {
                    continue;
                }
                if (!net.officefloor.hq.app.claim.Claim.PROOF_KINDS.contains(kind)) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown proof kind: " + kind);
                }
                if (!kinds.contains(kind)) {
                    kinds.add(kind);
                }
            }
        }
        String value = kinds.isEmpty() ? null : String.join(",", kinds);
        Sheet sheet = sheets.lock(sheetId, user);
        sheet.setProofKinds(value);
        Sheet saved = sheetRepository.saveAndFlush(sheet);
        audit.recordOnCommit("SETTING_CHANGED sheet=" + sheetId + " by=" + user + " key=proof-kinds value="
                + (value == null ? "" : value));
        return saved;
    }

    /** The sheet's default grade, or null when blank (A). */
    @Transactional(readOnly = true)
    public String defaultGrade(String sheetId) {
        return sheetRepository.findById(sheetId).map(Sheet::getDefaultGrade).orElse(null);
    }

    /** Set the sheet's default grade: one of the grades, or null (blank) for A. Not dated; changing
     *  it changes no one. Anything else is refused. */
    @Transactional
    public Sheet setDefaultGrade(String sheetId, String user, String grade) {
        String value = grade == null || grade.isBlank() ? null : grade.trim();
        if (value != null && !sheets.isGrade(sheetId, value)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Not a grade: " + value);
        }
        Sheet sheet = sheets.lock(sheetId, user);
        sheet.setDefaultGrade(value);
        Sheet saved = sheetRepository.saveAndFlush(sheet);
        audit.recordOnCommit("SETTING_CHANGED sheet=" + sheetId + " by=" + user + " key=default-grade value="
                + (value == null ? "" : value));
        return saved;
    }

    /** The sheet's parent sheet id, or null when none. */
    @Transactional(readOnly = true)
    public String parent(String sheetId) {
        return sheetRepository.findById(sheetId).map(Sheet::getParentId).orElse(null);
    }

    /** Set the sheet's parent sheet; null (blank) is none. Not dated. The parent must be a sheet
     *  that exists, not this sheet, and not one that has this sheet as an ancestor. Where a grade
     *  has no rate in force on a date, the parent's (and so on up) is used, so the figures may move. */
    @Transactional
    public Sheet setParent(String sheetId, String user, String parentId) {
        Sheet sheet = sheets.lock(sheetId, user);
        if (parentId != null) {
            if (parentId.equals(sheetId)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A sheet cannot be its own parent");
            }
            if (!sheetRepository.existsById(parentId)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No such sheet");
            }
            java.util.Set<String> seen = new java.util.HashSet<>();
            String at = parentId;
            while (at != null && seen.add(at)) {
                if (at.equals(sheetId)) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                            "The parent cannot be a sheet that has this sheet as an ancestor");
                }
                at = sheetRepository.findById(at).map(Sheet::getParentId).orElse(null);
            }
        }
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        sheet.setParentId(parentId);
        Sheet saved = sheetRepository.saveAndFlush(sheet);
        audit.recordOnCommit("SETTING_CHANGED sheet=" + sheetId + " by=" + user + " key=parent value="
                + (parentId == null ? "" : parentId));
        rollup.recordChanges(sheetId, user, before);
        return saved;
    }

    /** The permission matrix as set: each action's roles (comma separated), blank when the
     *  standing rule applies. */
    @Transactional(readOnly = true)
    public Map<Permission, String> permissions(String sheetId) {
        Map<Permission, String> matrix = new EnumMap<>(Permission.class);
        for (Permission p : Permission.values()) {
            matrix.put(p, "");
        }
        for (SheetPermission sp : permissions.findBySheetId(sheetId)) {
            Permission.parse(sp.getAction()).ifPresent(p -> matrix.put(p, sp.getRoles()));
        }
        return matrix;
    }

    /** The roles that may take an action on the sheet: those set, else the standing rule. */
    @Transactional(readOnly = true)
    public Set<Role> allowedRoles(String sheetId, Permission action) {
        String set = permissions.findBySheetIdAndAction(sheetId, action.code()).map(SheetPermission::getRoles)
                .orElse("");
        Set<Role> allowed = EnumSet.noneOf(Role.class);
        for (String code : set.split(",")) {
            Role.parse(code).ifPresent(allowed::add);
        }
        return allowed.isEmpty() ? action.standing() : allowed;
    }

    /** Refuses an action the user's role is not allowed on the sheet, with the given message. */
    @Transactional(readOnly = true)
    public void requireAllowed(String sheetId, String user, Permission action, String refusal) {
        if (!allowedRoles(sheetId, action).contains(roleOf(sheetId, user))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, refusal);
        }
    }

    /** Set the roles that may take an action: a comma separated list of roles, or blank for the
     *  standing rule. A list naming something that is not a role is refused. */
    @Transactional
    public String setPermission(String sheetId, String user, Permission action, String rolesText) {
        String value = normalise(rolesText);
        sheets.lock(sheetId, user);
        SheetPermission saved = permissions.findBySheetIdAndAction(sheetId, action.code())
                .map(p -> {
                    p.setRoles(value);
                    return p;
                })
                .orElseGet(() -> new SheetPermission(sheetId, action, value));
        permissions.saveAndFlush(saved);
        audit.recordOnCommit("SETTING_CHANGED sheet=" + sheetId + " by=" + user + " key=" + action.key()
                + " value=" + value);
        return value;
    }

    /** A roles list as stored: each role's code, trimmed, in the order given, without repeats,
     *  joined by commas; blank stays blank. */
    private static String normalise(String rolesText) {
        String text = rolesText == null ? "" : rolesText.trim();
        if (text.isEmpty()) {
            return "";
        }
        List<String> codes = new ArrayList<>();
        for (String part : text.split(",")) {
            Role role = Role.parse(part)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "No such role"));
            if (!codes.contains(role.code())) {
                codes.add(role.code());
            }
        }
        return String.join(",", codes);
    }
}
