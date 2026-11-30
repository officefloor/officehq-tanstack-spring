package net.officefloor.hq.app.access;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetNotFoundException;
import net.officefloor.hq.app.sheet.SheetRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Who may do what on a sheet: each user name's role and the clerk limit. */
@Service
public class AccessService {

    private final RoleRepository roles;
    private final SheetRepository sheets;
    private final Audit audit;
    private final RollupService rollup;
    private final GradeTermsRepository gradeTerms;

    public AccessService(RoleRepository roles, SheetRepository sheets, Audit audit, RollupService rollup,
            GradeTermsRepository gradeTerms) {
        this.gradeTerms = gradeTerms;
        this.rollup = rollup;
        this.roles = roles;
        this.sheets = sheets;
        this.audit = audit;
    }

    private Sheet sheet(String sheetId) {
        return sheets.findById(sheetId).orElseThrow(() -> new SheetNotFoundException(sheetId));
    }

    /** The sheet's role assignments, by user name. */
    @Transactional(readOnly = true)
    public List<RoleAssignment> roles(String sheetId) {
        sheet(sheetId);
        return roles.findBySheetIdOrderByUserAsc(sheetId);
    }

    /** The user's role on the sheet: clerk unless assigned another. */
    @Transactional(readOnly = true)
    public Role roleOf(String sheetId, String user) {
        return roles.findBySheetIdAndUser(sheetId, user.trim()).map(RoleAssignment::getRole).orElse(Role.clerk);
    }

    /** Assign a role to a user name on the sheet. */
    @Transactional
    public RoleAssignment setRole(String sheetId, String by, String user, String roleName) {
        sheet(sheetId);
        Role role = Role.parse(roleName.trim());
        if (role == null) {
            throw new InvalidRoleException(roleName);
        }
        String name = user.trim();
        RoleAssignment assignment = roles.findBySheetIdAndUser(sheetId, name)
                .orElseGet(() -> new RoleAssignment(sheetId, name, role));
        assignment.setRole(role);
        assignment = roles.saveAndFlush(assignment);
        audit.change("ROLE_SET", sheetId, by, "user=" + name, "role=" + role.name());
        return assignment;
    }

    /** The sheet's clerk limit; null for no limit. */
    @Transactional(readOnly = true)
    public BigDecimal clerkLimit(String sheetId) {
        return sheet(sheetId).getClerkLimit();
    }

    /** Change the sheet's clerk limit (null: no limit). */
    @Transactional
    public BigDecimal setClerkLimit(String sheetId, String by, BigDecimal limit) {
        Sheet sheet = sheet(sheetId);
        sheet.setClerkLimit(limit);
        sheets.flush();
        audit.change("SETTING_CHANGED", sheetId, by, "key=clerk-limit",
                "value=" + (limit == null ? "" : limit.toPlainString()));
        return limit;
    }

    /** Save the settings given: the clerk limit when `setLimit` (null: no limit), then the floor when
     *  not null, then the terms when not null, then the late percent when not null, then the policy
     *  date when `setPolicyDate` (null: blank), then the period numbering from-date when
     *  `setPeriodNumberingFrom` (null: blank), then each grade's own terms given, by grade (null:
     *  cleared, the grade then uses the sheet's terms), then the cap when `setCap` (null: none). Each is recorded as saved. */
    @Transactional
    public void saveSettings(String sheetId, String by, boolean setLimit, BigDecimal limit, BigDecimal floor,
            Integer terms, BigDecimal latePct, boolean setPolicyDate, LocalDate policyDate,
            boolean setPeriodNumberingFrom, LocalDate periodNumberingFrom, Map<String, Integer> termsByGrade,
            boolean setCap, BigDecimal cap) {
        sheet(sheetId);
        if (setLimit) {
            setClerkLimit(sheetId, by, limit);
        }
        if (floor != null) {
            setFloor(sheetId, by, floor);
        }
        if (terms != null) {
            setTerms(sheetId, by, terms);
        }
        if (latePct != null) {
            setLatePct(sheetId, by, latePct);
        }
        if (setPolicyDate) {
            setPolicyDate(sheetId, by, policyDate);
        }
        if (setPeriodNumberingFrom) {
            setPeriodNumberingFrom(sheetId, by, periodNumberingFrom);
        }
        termsByGrade.forEach((grade, days) -> setGradeTerms(sheetId, by, grade, days));
        if (setCap) {
            setCap(sheetId, by, cap);
        }
    }

    /** Each grade's own terms on the sheet, by grade; a grade not here uses the sheet's terms. */
    @Transactional(readOnly = true)
    public Map<String, Integer> gradeTerms(String sheetId) {
        Map<String, Integer> byGrade = new LinkedHashMap<>();
        for (GradeTerms t : gradeTerms.findBySheetIdOrderByGradeAsc(sheetId)) {
            byGrade.put(t.getGrade(), t.getTerms());
        }
        return byGrade;
    }

    /** Set a grade's own terms (null: clear them, the grade then uses the sheet's terms). Only claims
     *  created from now on follow them: a claim's due-by is fixed when it is created. */
    @Transactional
    public void setGradeTerms(String sheetId, String by, String grade, Integer days) {
        sheet(sheetId);
        GradeTerms.Key key = new GradeTerms.Key(sheetId, grade);
        if (days == null) {
            gradeTerms.findById(key).ifPresent(gradeTerms::delete);
        } else {
            GradeTerms t = gradeTerms.findById(key).orElseGet(() -> new GradeTerms(sheetId, grade, days));
            t.setTerms(days);
            gradeTerms.save(t);
        }
        gradeTerms.flush();
        audit.change("SETTING_CHANGED", sheetId, by, "key=terms-" + grade, "value=" + (days == null ? "" : days));
    }

    /** The terms in force for a grade: its own when set, else the sheet's; the sheet's for no grade. */
    @Transactional(readOnly = true)
    public int termsFor(String sheetId, String grade) {
        if (grade != null) {
            var own = gradeTerms.findById(new GradeTerms.Key(sheetId, grade));
            if (own.isPresent()) {
                return own.get().getTerms();
            }
        }
        return terms(sheetId);
    }

    /** The sheet's period numbering from-date; null when blank (off). */
    @Transactional(readOnly = true)
    public LocalDate periodNumberingFrom(String sheetId) {
        return sheet(sheetId).getPeriodNumberingFrom();
    }

    /** Change the sheet's period numbering from-date (null: blank, off). Only claims opened from now
     *  on follow it: numbers already given are kept. */
    @Transactional
    public LocalDate setPeriodNumberingFrom(String sheetId, String by, LocalDate from) {
        Sheet sheet = sheet(sheetId);
        sheet.setPeriodNumberingFrom(from);
        sheets.flush();
        audit.change("SETTING_CHANGED", sheetId, by, "key=period-numbering-from",
                "value=" + (from == null ? "" : from.toString()));
        return from;
    }

    /** The sheet's policy date as set; null when blank (the sheet's today is then in force). */
    @Transactional(readOnly = true)
    public LocalDate policyDate(String sheetId) {
        return sheet(sheetId).getPolicyDate();
    }

    /** Change the sheet's policy date (null: blank); every live figure's rounding follows it. */
    @Transactional
    public LocalDate setPolicyDate(String sheetId, String by, LocalDate policyDate) {
        Sheet sheet = sheet(sheetId);
        RollupService.Snapshot before = rollup.capture(sheetId);
        sheet.setPolicyDate(policyDate);
        sheets.flush();
        audit.change("SETTING_CHANGED", sheetId, by, "key=policy-date",
                "value=" + (policyDate == null ? "" : policyDate.toString()));
        rollup.record(sheetId, by, before);
        return policyDate;
    }

    /** The sheet's cap: the most a person's due-total may be; null for none. */
    @Transactional(readOnly = true)
    public BigDecimal cap(String sheetId) {
        return sheet(sheetId).getCap();
    }

    /** Change the sheet's cap (null: none); every due-total (and so every total of them) follows it. */
    @Transactional
    public BigDecimal setCap(String sheetId, String by, BigDecimal cap) {
        Sheet sheet = sheet(sheetId);
        RollupService.Snapshot before = rollup.capture(sheetId);
        sheet.setCap(cap);
        sheets.flush();
        audit.change("SETTING_CHANGED", sheetId, by, "key=cap", "value=" + (cap == null ? "" : cap.toPlainString()));
        rollup.record(sheetId, by, before);
        return cap;
    }

    /** The sheet's late percent: what an overdue claim's due gains per full 30 days overdue. */
    @Transactional(readOnly = true)
    public BigDecimal latePct(String sheetId) {
        return sheet(sheetId).getLatePct();
    }

    /** Change the sheet's late percent; every live late charge (and so every live total) follows it. */
    @Transactional
    public BigDecimal setLatePct(String sheetId, String by, BigDecimal latePct) {
        Sheet sheet = sheet(sheetId);
        RollupService.Snapshot before = rollup.capture(sheetId);
        sheet.setLatePct(latePct);
        sheets.flush();
        audit.change("SETTING_CHANGED", sheetId, by, "key=late-pct",
                "value=" + latePct.setScale(2).toPlainString());
        rollup.record(sheetId, by, before);
        return latePct;
    }

    /** The sheet's terms: the days after its date a claim is due by. */
    @Transactional(readOnly = true)
    public int terms(String sheetId) {
        return sheet(sheetId).getTerms();
    }

    /** Change the sheet's terms; only claims created from now on (of a grade without its own terms)
     *  follow them: a claim's due-by is fixed when it is created. */
    @Transactional
    public int setTerms(String sheetId, String by, int terms) {
        Sheet sheet = sheet(sheetId);
        sheet.setTerms(terms);
        sheets.flush();
        audit.change("SETTING_CHANGED", sheetId, by, "key=terms", "value=" + terms);
        return terms;
    }

    /** The sheet's floor: the least a claim's live due may be. */
    @Transactional(readOnly = true)
    public BigDecimal floor(String sheetId) {
        return sheet(sheetId).getFloor();
    }

    /** Change the sheet's floor; every live due (and so every live total) follows it. */
    @Transactional
    public BigDecimal setFloor(String sheetId, String by, BigDecimal floor) {
        Sheet sheet = sheet(sheetId);
        RollupService.Snapshot before = rollup.capture(sheetId);
        sheet.setFloor(floor);
        sheets.flush();
        audit.change("SETTING_CHANGED", sheetId, by, "key=floor", "value=" + floor.setScale(2).toPlainString());
        rollup.record(sheetId, by, before);
        return floor;
    }

    /** Whether the user may settle a claim of this due outright: a due of n/a (null) is within any
     *  limit, and a steward settles anything; a clerk's settle above the limit waits for approval. */
    @Transactional(readOnly = true)
    public boolean maySettle(String sheetId, String user, BigDecimal due) {
        BigDecimal limit = clerkLimit(sheetId);
        if (limit == null || due == null || due.compareTo(limit) <= 0) {
            return true;
        }
        return roleOf(sheetId, user) == Role.steward;
    }
}
