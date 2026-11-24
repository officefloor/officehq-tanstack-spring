package net.officefloor.hq.app.role;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** The sheet's roles (clerk, the default, or steward, per user name) and its clerk limit. */
@Service
public class RoleService {

    private final SheetRoleRepository roles;
    private final SheetService sheets;
    private final Audit audit;
    private final RollupService rollup;

    public RoleService(SheetRoleRepository roles, SheetService sheets, Audit audit, RollupService rollup) {
        this.rollup = rollup;
        this.roles = roles;
        this.sheets = sheets;
        this.audit = audit;
    }

    @Transactional
    public List<SheetRole> list(String sheetId, String user) {
        sheets.load(sheetId, user);
        return roles.findBySheetIdOrderByUserNameAsc(sheetId);
    }

    /** Gives the named user a role on the sheet, replacing the one they had. */
    @Transactional
    public SheetRole setRole(String sheetId, String user, String name, String role) {
        sheets.lock(sheetId, user);
        SheetRole r = roles.findBySheetIdAndUserName(sheetId, name)
                .orElseGet(() -> new SheetRole(sheetId, name, role));
        r.setRole(role);
        SheetRole saved;
        try {
            saved = roles.saveAndFlush(r);
        } catch (DataIntegrityViolationException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "role set meanwhile; try again");
        }
        audit.recordChange("ROLE_SET sheet=" + sheetId + " by=" + user + " user=" + name + " role=" + role);
        return saved;
    }

    /** The role the named user has on the sheet: clerk unless set otherwise. */
    @Transactional
    public String roleOf(String sheetId, String name) {
        return roles.findBySheetIdAndUserName(sheetId, name).map(SheetRole::getRole).orElse(SheetRole.CLERK);
    }

    /** Sets the sheet's clerk limit (null: no limit). */
    @Transactional
    public Sheet setClerkLimit(String sheetId, String user, BigDecimal limit) {
        Sheet sheet = sheets.lock(sheetId, user);
        BigDecimal scaled = limit == null ? null : limit.setScale(2, RoundingMode.UNNECESSARY);
        sheet.setClerkLimit(scaled);
        audit.recordChange("SETTING_CHANGED sheet=" + sheetId + " by=" + user + " key=clerk-limit value="
                + (scaled == null ? "" : scaled.toPlainString()));
        return sheet;
    }

    /** Sets the sheet's floor: every live due is at least it. Moves the figures of every claim
     *  whose due is live, so the change is followed by how it moved the rollup. */
    @Transactional
    public Sheet setFloor(String sheetId, String user, BigDecimal floor) {
        Sheet sheet = sheets.lock(sheetId, user);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        BigDecimal scaled = floor.setScale(2, RoundingMode.UNNECESSARY);
        sheet.setFloor(scaled);
        audit.recordChange("SETTING_CHANGED sheet=" + sheetId + " by=" + user + " key=floor value=" + scaled.toPlainString());
        rollup.recordMoves(sheetId, user, before);
        return sheet;
    }

    /** Sets the sheet's cap (null: no cap): a person's due-total is at most it. Moves capped
     *  due-totals, so it is followed by how it moved the rollup. */
    @Transactional
    public Sheet setCap(String sheetId, String user, BigDecimal cap) {
        Sheet sheet = sheets.lock(sheetId, user);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        BigDecimal scaled = cap == null ? null : cap.setScale(2, RoundingMode.UNNECESSARY);
        sheet.setCap(scaled);
        audit.recordChange("SETTING_CHANGED sheet=" + sheetId + " by=" + user + " key=cap value="
                + (scaled == null ? "" : scaled.toPlainString()));
        rollup.recordMoves(sheetId, user, before);
        return sheet;
    }

    /** Sets the sheet's terms in days: a claim then created for a person whose grade has no terms
     *  of its own is due by its date plus them. A claim's due-by is fixed when it is created, so
     *  this moves no due and no rollup lines follow. */
    @Transactional
    public Sheet setTerms(String sheetId, String user, int terms) {
        Sheet sheet = sheets.lock(sheetId, user);
        sheet.setTerms(terms);
        audit.recordChange("SETTING_CHANGED sheet=" + sheetId + " by=" + user + " key=terms value=" + terms);
        return sheet;
    }

    /** Sets a grade's own terms in days: a claim then created for a person of that grade (on the
     *  claim's date) is due by its date plus them. A claim's due-by is fixed when it is created, so
     *  this moves no due. */
    @Transactional
    public Sheet setGradeTerms(String sheetId, String user, String grade, int terms) {
        Sheet sheet = sheets.lock(sheetId, user);
        sheet.setGradeTerms(grade, terms);
        audit.recordChange("SETTING_CHANGED sheet=" + sheetId + " by=" + user + " key=terms-" + grade + " value=" + terms);
        return sheet;
    }

    /** Sets the sheet's late percent: an overdue claim's due gains it of its figure for every full
     *  30 days overdue. Moves the dues of overdue claims, so it is followed by how it moved the rollup. */
    @Transactional
    public Sheet setLatePct(String sheetId, String user, BigDecimal pct) {
        Sheet sheet = sheets.lock(sheetId, user);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        BigDecimal scaled = pct.setScale(2, RoundingMode.UNNECESSARY);
        sheet.setLatePct(scaled);
        audit.recordChange("SETTING_CHANGED sheet=" + sheetId + " by=" + user + " key=late-pct value=" + scaled.toPlainString());
        rollup.recordMoves(sheetId, user, before);
        return sheet;
    }

    /** Sets the sheet's rounding policy date (null: the sheet's today): a claim dated before it rounds
     *  half up, one on or after it half to even. Moves live figures, so it is followed by how it
     *  moved the rollup. */
    @Transactional
    public Sheet setPolicyDate(String sheetId, String user, java.time.LocalDate date) {
        Sheet sheet = sheets.lock(sheetId, user);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        sheet.setPolicyDate(date);
        audit.recordChange("SETTING_CHANGED sheet=" + sheetId + " by=" + user + " key=policy-date value="
                + (date == null ? "" : date.toString()));
        rollup.recordMoves(sheetId, user, before);
        return sheet;
    }

    /** Sets the sheet's period-numbering-from date (null: off). Numbers already given out stay. */
    @Transactional
    public Sheet setPeriodNumberingFrom(String sheetId, String user, java.time.LocalDate date) {
        Sheet sheet = sheets.lock(sheetId, user);
        sheet.setPeriodNumberingFrom(date);
        audit.recordChange("SETTING_CHANGED sheet=" + sheetId + " by=" + user + " key=period-numbering-from value="
                + (date == null ? "" : date.toString()));
        return sheet;
    }

    /** Whether the user may settle a claim with this due outright: a due of n/a (null) is within any
     *  limit, and a steward settles anything; a clerk's settle above the clerk limit is left PENDING
     *  for a steward to approve instead. */
    @Transactional
    public boolean maySettle(Sheet sheet, String user, BigDecimal due) {
        BigDecimal limit = sheet.getClerkLimit();
        if (limit == null || due == null || due.compareTo(limit) <= 0) {
            return true;
        }
        return isSteward(sheet.getId(), user);
    }

    /** Whether the named user is a steward of the sheet. */
    @Transactional
    public boolean isSteward(String sheetId, String user) {
        return SheetRole.STEWARD.equals(roleOf(sheetId, user));
    }
}
