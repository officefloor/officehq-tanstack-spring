package net.officefloor.hq.app.access;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.person.Grade;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetNotFoundException;
import net.officefloor.hq.app.sheet.SheetRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The sheet's roles (clerk or steward, by user name), its clerk limit, its floor, its terms, its late percent and its policy date. */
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

    /** The sheet's clerk limit; null when there is none. */
    @Transactional(readOnly = true)
    public BigDecimal clerkLimit(String sheet) {
        return requireSheet(sheet).getClerkLimit();
    }

    /** Sets the sheet's clerk limit (null: no limit), writing SETTING_CHANGED. */
    @Transactional
    public BigDecimal setClerkLimit(String sheet, String user, BigDecimal limit) {
        Sheet s = requireSheet(sheet);
        BigDecimal value = limit == null ? null : limit.setScale(2);
        s.setClerkLimit(value);
        sheets.flush();
        audit.recordOnCommit("SETTING_CHANGED sheet=" + sheet + " by=" + user.strip() + " key=clerk-limit value="
                + (value == null ? "" : value.toPlainString()));
        return value;
    }

    /** The sheet's floor: the least a claim's live due can be. */
    @Transactional(readOnly = true)
    public BigDecimal floor(String sheet) {
        return requireSheet(sheet).getFloor();
    }

    /** Sets the sheet's floor, writing SETTING_CHANGED. */
    @Transactional
    public BigDecimal setFloor(String sheet, String user, BigDecimal floor) {
        Sheet s = requireSheet(sheet);
        BigDecimal value = floor.setScale(2);
        s.setFloor(value);
        sheets.flush();
        audit.recordOnCommit("SETTING_CHANGED sheet=" + sheet + " by=" + user.strip() + " key=floor value="
                + value.toPlainString());
        return value;
    }

    /** The sheet's cap: the most a person's due-total can be; null when there is none. */
    @Transactional(readOnly = true)
    public BigDecimal cap(String sheet) {
        return requireSheet(sheet).getCap();
    }

    /** Sets the sheet's cap (null: no cap), writing SETTING_CHANGED. */
    @Transactional
    public BigDecimal setCap(String sheet, String user, BigDecimal cap) {
        Sheet s = requireSheet(sheet);
        BigDecimal value = cap == null ? null : cap.setScale(2);
        s.setCap(value);
        sheets.flush();
        audit.recordOnCommit("SETTING_CHANGED sheet=" + sheet + " by=" + user.strip() + " key=cap value="
                + (value == null ? "" : value.toPlainString()));
        return value;
    }

    /** The sheet's terms: how many days after its date a claim is due by. */
    @Transactional(readOnly = true)
    public int terms(String sheet) {
        return requireSheet(sheet).getTerms();
    }

    /** Sets the sheet's terms in days, writing SETTING_CHANGED. */
    @Transactional
    public int setTerms(String sheet, String user, int terms) {
        Sheet s = requireSheet(sheet);
        s.setTerms(terms);
        sheets.flush();
        audit.recordOnCommit("SETTING_CHANGED sheet=" + sheet + " by=" + user.strip() + " key=terms value=" + terms);
        return terms;
    }

    /** The terms in force for each grade: its own terms when set, else the sheet's terms. */
    @Transactional(readOnly = true)
    public Map<Grade, Integer> termsByGrade(String sheet) {
        requireSheet(sheet);
        return sheetService.termsByGrade(sheet);
    }

    /** Sets the grade's own terms in days, writing SETTING_CHANGED with key terms-<grade>. */
    @Transactional
    public int setTerms(String sheet, String user, Grade grade, int terms) {
        requireSheet(sheet);
        sheetService.setTerms(sheet, grade, terms);
        audit.recordOnCommit("SETTING_CHANGED sheet=" + sheet + " by=" + user.strip() + " key=terms-" + grade
                + " value=" + terms);
        return terms;
    }

    /** The sheet's late percent. */
    @Transactional(readOnly = true)
    public BigDecimal latePct(String sheet) {
        return requireSheet(sheet).getLatePct();
    }

    /** Sets the sheet's late percent, writing SETTING_CHANGED. */
    @Transactional
    public BigDecimal setLatePct(String sheet, String user, BigDecimal latePct) {
        Sheet s = requireSheet(sheet);
        BigDecimal value = latePct.setScale(2);
        s.setLatePct(value);
        sheets.flush();
        audit.recordOnCommit("SETTING_CHANGED sheet=" + sheet + " by=" + user.strip() + " key=late-pct value="
                + value.toPlainString());
        return value;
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
