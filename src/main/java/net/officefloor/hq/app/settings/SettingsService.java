package net.officefloor.hq.app.settings;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** A sheet's settings: the role each user name holds, the clerk limit, the floor, the terms, the late percent, the policy date and the cap. */
@Service
public class SettingsService {

    private final SheetRoleRepository roles;
    private final SheetService sheets;
    private final Audit audit;

    public SettingsService(SheetRoleRepository roles, SheetService sheets, Audit audit) {
        this.roles = roles;
        this.sheets = sheets;
        this.audit = audit;
    }

    /** The roles set on the sheet, by user name. */
    @Transactional
    public List<SheetRole> roles(String sheetId, String user) {
        sheets.load(sheetId, user);
        return roles.findBySheetIdOrderByUserNameAsc(sheetId);
    }

    /** Assign a role to a user name. */
    @Transactional
    public SheetRole setRole(String sheetId, String user, String name, Role role) {
        sheets.load(sheetId, user);
        SheetRole held = roles.findBySheetIdAndUserName(sheetId, name).orElse(null);
        if (held == null) {
            held = new SheetRole(sheetId, name, role);
        } else {
            held.setRole(role);
        }
        SheetRole saved = roles.saveAndFlush(held);
        audit.change("ROLE_SET", sheetId, user, "user=" + name, "role=" + role.value());
        return saved;
    }

    /** The role a user name holds on the sheet: clerk unless set otherwise. */
    @Transactional
    public Role roleOf(String sheetId, String name) {
        return roles.findBySheetIdAndUserName(sheetId, name).map(SheetRole::getRole).orElse(Role.CLERK);
    }

    /** The sheet, with all its settings. */
    @Transactional
    public Sheet sheet(String sheetId, String user) {
        return sheets.load(sheetId, user);
    }

    /** The sheet's clerk limit; null for no limit. */
    @Transactional
    public BigDecimal clerkLimit(String sheetId, String user) {
        return sheets.load(sheetId, user).getClerkLimit();
    }

    /** Change the sheet's clerk limit (null: no limit). */
    @Transactional
    public Sheet setClerkLimit(String sheetId, String user, BigDecimal limit) {
        BigDecimal value = limit == null ? null : limit.setScale(2, RoundingMode.UNNECESSARY);
        Sheet saved = sheets.setClerkLimit(sheetId, user, value);
        audit.change("SETTING_CHANGED", sheetId, user, "key=clerk-limit",
                "value=" + (value == null ? "" : value.toPlainString()));
        return saved;
    }

    /**
     * Save the settings the form changed, in one go: the clerk limit when {@code setLimit} (null: no
     * limit), then the floor when it is given, then the terms when they are given, then each grade's
     * own terms given (A, B, C), then the late
     * percent when it is given, then the policy date when {@code setPolicyDate} (null: blank, the
     * sheet's today), then the period numbering from-date when {@code setPeriodNumberingFrom} (null: off), then the cap when
     * {@code setCap} (null: none).
     */
    @Transactional
    public Sheet save(String sheetId, String user, boolean setLimit, BigDecimal limit, BigDecimal floor,
            Integer terms, Map<String, Integer> gradeTerms, BigDecimal latePct, boolean setPolicyDate, LocalDate policyDate,
            boolean setPeriodNumberingFrom, LocalDate periodNumberingFrom, boolean setCap, BigDecimal cap) {
        Sheet saved = sheets.load(sheetId, user);
        if (setLimit) {
            saved = setClerkLimit(sheetId, user, limit);
        }
        if (floor != null) {
            saved = setFloor(sheetId, user, floor);
        }
        if (terms != null) {
            saved = setTerms(sheetId, user, terms);
        }
        if (gradeTerms != null) {
            for (String grade : GRADES) {
                Integer t = gradeTerms.get(grade);
                if (t != null) {
                    saved = setGradeTerms(sheetId, user, grade, t);
                }
            }
        }
        if (latePct != null) {
            saved = setLatePct(sheetId, user, latePct);
        }
        if (setPolicyDate) {
            saved = setPolicyDate(sheetId, user, policyDate);
        }
        if (setPeriodNumberingFrom) {
            saved = setPeriodNumberingFrom(sheetId, user, periodNumberingFrom);
        }
        if (setCap) {
            saved = setCap(sheetId, user, cap);
        }
        return saved;
    }

    /** The sheet's floor (two decimals). */
    @Transactional
    public BigDecimal floor(String sheetId, String user) {
        return sheets.load(sheetId, user).getFloor();
    }

    /** Change the sheet's floor; ROLLUP/TOTALS lines follow for the figures it moves. */
    @Transactional
    public Sheet setFloor(String sheetId, String user, BigDecimal floor) {
        BigDecimal value = floor.setScale(2, RoundingMode.UNNECESSARY);
        return sheets.setFloor(sheetId, user, value, () -> audit.change("SETTING_CHANGED", sheetId, user,
                "key=floor", "value=" + value.toPlainString()));
    }

    /** Change the sheet's cap (null: none); ROLLUP/TOTALS lines follow for the due-totals it moves. */
    @Transactional
    public Sheet setCap(String sheetId, String user, BigDecimal cap) {
        BigDecimal value = cap == null ? null : cap.setScale(2, RoundingMode.UNNECESSARY);
        return sheets.setCap(sheetId, user, value, () -> audit.change("SETTING_CHANGED", sheetId, user,
                "key=cap", "value=" + (value == null ? "" : value.toPlainString())));
    }

    /** The sheet's terms (days). */
    @Transactional
    public int terms(String sheetId, String user) {
        return sheets.load(sheetId, user).getTerms();
    }

    /** Change the sheet's terms (days); ROLLUP/TOTALS lines follow for the late charges they move. */
    @Transactional
    public Sheet setTerms(String sheetId, String user, int terms) {
        return sheets.setTerms(sheetId, user, terms,
                () -> audit.change("SETTING_CHANGED", sheetId, user, "key=terms", "value=" + terms));
    }

    /** The grades terms can be set for. */
    public static final List<String> GRADES = List.of("A", "B", "C");

    /** Set a grade's own terms (days); claims already made keep their due-by. */
    @Transactional
    public Sheet setGradeTerms(String sheetId, String user, String grade, int terms) {
        Sheet saved = sheets.setGradeTerms(sheetId, user, grade, terms);
        audit.change("SETTING_CHANGED", sheetId, user, "key=terms-" + grade, "value=" + terms);
        return saved;
    }

    /** The sheet's late percent (two decimals). */
    @Transactional
    public BigDecimal latePct(String sheetId, String user) {
        return sheets.load(sheetId, user).getLatePct();
    }

    /** Change the sheet's late percent; ROLLUP/TOTALS lines follow for the figures it moves. */
    @Transactional
    public Sheet setLatePct(String sheetId, String user, BigDecimal latePct) {
        BigDecimal value = latePct.setScale(2, RoundingMode.UNNECESSARY);
        return sheets.setLatePct(sheetId, user, value, () -> audit.change("SETTING_CHANGED", sheetId, user,
                "key=late-pct", "value=" + value.toPlainString()));
    }

    /** The sheet's policy date; null when blank (the sheet's today). */
    @Transactional
    public LocalDate policyDate(String sheetId, String user) {
        return sheets.load(sheetId, user).getPolicyDate();
    }

    /** Change the sheet's policy date (null: blank); ROLLUP/TOTALS lines follow for the figures it moves. */
    @Transactional
    public Sheet setPolicyDate(String sheetId, String user, LocalDate policyDate) {
        return sheets.setPolicyDate(sheetId, user, policyDate, () -> audit.change("SETTING_CHANGED", sheetId, user,
                "key=policy-date", "value=" + (policyDate == null ? "" : policyDate.toString())));
    }

    /** The date period numbering starts from; null when off. */
    @Transactional
    public LocalDate periodNumberingFrom(String sheetId, String user) {
        return sheets.load(sheetId, user).getPeriodNumberingFrom();
    }

    /** Change the date period numbering starts from (null: off). */
    @Transactional
    public Sheet setPeriodNumberingFrom(String sheetId, String user, LocalDate from) {
        Sheet saved = sheets.setPeriodNumberingFrom(sheetId, user, from);
        audit.change("SETTING_CHANGED", sheetId, user, "key=period-numbering-from",
                "value=" + (from == null ? "" : from.toString()));
        return saved;
    }
}
