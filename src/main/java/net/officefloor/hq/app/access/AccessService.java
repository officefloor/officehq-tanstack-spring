package net.officefloor.hq.app.access;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.person.Grade;
import net.officefloor.hq.app.sheet.DatedSettings;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetNotFoundException;
import net.officefloor.hq.app.sheet.SheetRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The sheet's roles (clerk or steward, by user name), its dated settings (clerk limit, floor, terms, late percent, cap) and its policy date. */
@Service
public class AccessService {

    private final SheetRoleRepository roles;
    private final SheetRepository sheets;
    private final Audit audit;
    private final SheetService sheetService;

    public AccessService(SheetRoleRepository roles, SheetRepository sheets, Audit audit, SheetService sheetService) {
        this.sheetService = sheetService;
        this.roles = roles;
        this.sheets = sheets;
        this.audit = audit;
    }

    /** The roles assigned on the sheet, by user name. */
    @Transactional(readOnly = true)
    public List<SheetRole> roles(String sheet) {
        requireSheet(sheet);
        return roles.findBySheetIdOrderByUserName(sheet);
    }

    /** The user's role on the sheet: clerk unless assigned otherwise. */
    @Transactional(readOnly = true)
    public Role roleOf(String sheet, String user) {
        return roles.findBySheetIdAndUserName(sheet, user.strip()).map(SheetRole::getRole).orElse(Role.clerk);
    }

    /** Assigns the role to the user name, writing ROLE_SET. */
    @Transactional
    public SheetRole setRole(String sheet, String user, String name, Role role) {
        requireSheet(sheet);
        String who = name.strip();
        SheetRole r = roles.findBySheetIdAndUserName(sheet, who).orElse(null);
        if (r == null) {
            r = roles.saveAndFlush(new SheetRole(sheet, who, role));
        } else {
            r.setRole(role);
            roles.flush();
        }
        audit.recordOnCommit("ROLE_SET sheet=" + sheet + " by=" + user.strip() + " user=" + who + " role=" + role);
        return r;
    }

    /** The sheet's dated settings. */
    @Transactional(readOnly = true)
    public DatedSettings settings(String sheet) {
        requireSheet(sheet);
        return sheetService.settings(sheet);
    }

    /** The sheet's today: the date the settings shown are in force on. */
    @Transactional(readOnly = true)
    public LocalDate today(String sheet) {
        return requireSheet(sheet).getToday();
    }

    /** The clerk limit in force on the sheet's today; null when there is none. */
    @Transactional(readOnly = true)
    public BigDecimal clerkLimit(String sheet) {
        requireSheet(sheet);
        return sheetService.clerkLimit(sheet);
    }

    /** Records the clerk limit (null: no limit) from the date (null: the sheet's today), writing SETTING_CHANGED. */
    @Transactional
    public BigDecimal setClerkLimit(String sheet, String user, BigDecimal limit, LocalDate from) {
        BigDecimal value = limit == null ? null : limit.setScale(2);
        record(sheet, user, DatedSettings.CLERK_LIMIT, value == null ? null : value.toPlainString(), from);
        return value;
    }

    /** Records the floor from the date (null: the sheet's today), writing SETTING_CHANGED. */
    @Transactional
    public BigDecimal setFloor(String sheet, String user, BigDecimal floor, LocalDate from) {
        BigDecimal value = floor.setScale(2);
        record(sheet, user, DatedSettings.FLOOR, value.toPlainString(), from);
        return value;
    }

    /** Records the cap (null: no cap) from the date (null: the sheet's today), writing SETTING_CHANGED. */
    @Transactional
    public BigDecimal setCap(String sheet, String user, BigDecimal cap, LocalDate from) {
        BigDecimal value = cap == null ? null : cap.setScale(2);
        record(sheet, user, DatedSettings.CAP, value == null ? null : value.toPlainString(), from);
        return value;
    }

    /** Records the proof threshold (null: none) from the date (null: the sheet's today), writing SETTING_CHANGED. */
    @Transactional
    public BigDecimal setProofThreshold(String sheet, String user, BigDecimal threshold, LocalDate from) {
        BigDecimal value = threshold == null ? null : threshold.setScale(2);
        record(sheet, user, DatedSettings.PROOF_THRESHOLD, value == null ? null : value.toPlainString(), from);
        return value;
    }

    /** Records the sheet's terms in days from the date (null: the sheet's today), writing SETTING_CHANGED. */
    @Transactional
    public int setTerms(String sheet, String user, int terms, LocalDate from) {
        record(sheet, user, DatedSettings.TERMS, Integer.toString(terms), from);
        return terms;
    }

    /** Records the grade's own terms in days from the date, writing SETTING_CHANGED with key terms-<grade>. */
    @Transactional
    public int setTerms(String sheet, String user, Grade grade, int terms, LocalDate from) {
        record(sheet, user, DatedSettings.termsKey(grade), Integer.toString(terms), from);
        return terms;
    }

    /** Records the late percent from the date (null: the sheet's today), writing SETTING_CHANGED. */
    @Transactional
    public BigDecimal setLatePct(String sheet, String user, BigDecimal latePct, LocalDate from) {
        BigDecimal value = latePct.setScale(2);
        record(sheet, user, DatedSettings.LATE_PCT, value.toPlainString(), from);
        return value;
    }

    /**
     * Records a dated setting's value (null: blank) from the date given, else from the sheet's today,
     * writing SETTING_CHANGED (with from=<date> at its end when a date was given).
     */
    private void record(String sheet, String user, String key, String value, LocalDate from) {
        Sheet s = requireSheet(sheet);
        sheetService.record(sheet, key, from != null ? from : s.getToday(), value);
        audit.recordOnCommit("SETTING_CHANGED sheet=" + sheet + " by=" + user.strip() + " key=" + key + " value="
                + (value == null ? "" : value) + (from != null ? " from=" + from : ""));
    }

    /** The sheet's policy date as set; null when blank (the sheet's today is used). */
    @Transactional(readOnly = true)
    public LocalDate policyDate(String sheet) {
        return requireSheet(sheet).getPolicyDate();
    }

    /** Sets the sheet's policy date (null: blank, the sheet's today), writing SETTING_CHANGED. */
    @Transactional
    public LocalDate setPolicyDate(String sheet, String user, LocalDate policyDate) {
        Sheet s = requireSheet(sheet);
        s.setPolicyDate(policyDate);
        sheets.flush();
        audit.recordOnCommit("SETTING_CHANGED sheet=" + sheet + " by=" + user.strip() + " key=policy-date value="
                + (policyDate == null ? "" : policyDate.toString()));
        return policyDate;
    }

    /** The sheet's period numbering from-date; null when blank (off). */
    @Transactional(readOnly = true)
    public LocalDate periodNumberingFrom(String sheet) {
        return requireSheet(sheet).getPeriodNumberingFrom();
    }

    /** Sets the sheet's period numbering from-date (null: blank, off), writing SETTING_CHANGED. */
    @Transactional
    public LocalDate setPeriodNumberingFrom(String sheet, String user, LocalDate from) {
        Sheet s = requireSheet(sheet);
        s.setPeriodNumberingFrom(from);
        sheets.flush();
        audit.recordOnCommit("SETTING_CHANGED sheet=" + sheet + " by=" + user.strip()
                + " key=period-numbering-from value=" + (from == null ? "" : from.toString()));
        return from;
    }

    /**
     * Whether the user may settle a claim of the due outright: a clerk may not when it is above the
     * clerk limit (the claim then goes PENDING for a steward). A steward settles anything; an
     * unknown due (n/a) is within any limit.
     */
    @Transactional(readOnly = true)
    public boolean maySettle(String sheet, String user, BigDecimal due) {
        BigDecimal limit = clerkLimit(sheet);
        if (limit == null || due == null || due.compareTo(limit) <= 0) {
            return true;
        }
        return roleOf(sheet, user) == Role.steward;
    }

    /** Whether the user is a steward on the sheet. */
    @Transactional(readOnly = true)
    public boolean isSteward(String sheet, String user) {
        return roleOf(sheet, user) == Role.steward;
    }

    private Sheet requireSheet(String sheet) {
        return sheets.findById(sheet).orElseThrow(() -> new SheetNotFoundException(sheet));
    }
}
