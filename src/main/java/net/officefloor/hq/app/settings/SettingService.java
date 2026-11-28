package net.officefloor.hq.app.settings;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import net.officefloor.hq.app.rollup.Rollup;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** A sheet's settings (the clerk limit) and the roles it gives user names. */
@Service
public class SettingService {

    private final SettingRepository settings;
    private final UserRoleRepository roles;
    private final SheetService sheets;
    private final Rollup rollup;
    private final ApplicationEventPublisher events;

    public SettingService(SettingRepository settings, UserRoleRepository roles, SheetService sheets, Rollup rollup,
                          ApplicationEventPublisher events) {
        this.rollup = rollup;
        this.settings = settings;
        this.roles = roles;
        this.sheets = sheets;
        this.events = events;
    }

    /** A setting's value; empty when blank or never set. */
    @Transactional(readOnly = true)
    public Optional<String> value(String sheetId, String key) {
        return settings.findById(new Setting.Key(sheetId, key)).map(Setting::getValue);
    }

    /** The clerk limit; empty when there is none. */
    @Transactional(readOnly = true)
    public Optional<BigDecimal> clerkLimit(String sheetId) {
        return value(sheetId, Setting.CLERK_LIMIT).map(BigDecimal::new);
    }

    /** The period-numbering-from date; empty when blank (off). */
    @Transactional(readOnly = true)
    public Optional<java.time.LocalDate> periodNumberingFrom(String sheetId) {
        return value(sheetId, Setting.PERIOD_NUMBERING_FROM).filter(v -> !v.isBlank()).map(java.time.LocalDate::parse);
    }

    /** Save a setting (null: blank); recorded even when the value is unchanged. A change of the floor moves live dues,
     *  so the roll-up figures it moved are audited after it. */
    @Transactional
    public Setting set(String sheetId, String user, String key, String value) {
        sheets.load(sheetId, user);
        Rollup.Snapshot before = rollup.snapshot(sheetId);
        Setting s = settings.findById(new Setting.Key(sheetId, key)).orElseGet(() -> new Setting(sheetId, key, value));
        s.setValue(value);
        Setting saved = settings.saveAndFlush(s);
        events.publishEvent(SettingChanged.setting(user, saved));
        rollup.audit(sheetId, user, before);
        return saved;
    }

    /** The roles the sheet has assigned, by user name. */
    @Transactional(readOnly = true)
    public List<UserRole> roles(String sheetId) {
        return roles.findBySheetIdOrderByUserNameAsc(sheetId);
    }

    /** A user name's role on the sheet: a clerk unless assigned otherwise. */
    @Transactional(readOnly = true)
    public Role roleOf(String sheetId, String userName) {
        return roles.findById(new UserRole.Key(sheetId, userName)).map(UserRole::getRole).orElse(Role.CLERK);
    }

    @Transactional
    public UserRole setRole(String sheetId, String user, String userName, Role role) {
        sheets.load(sheetId, user);
        UserRole r = roles.findById(new UserRole.Key(sheetId, userName)).orElseGet(() -> new UserRole(sheetId, userName, role));
        r.setRole(role);
        UserRole saved = roles.saveAndFlush(r);
        events.publishEvent(SettingChanged.role(user, saved));
        return saved;
    }
}
