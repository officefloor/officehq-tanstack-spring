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
    private final DatedSettingRepository datedRepo;
    private final DatedSettings dated;
    private final UserRoleRepository roles;
    private final SheetService sheets;
    private final Rollup rollup;
    private final ApplicationEventPublisher events;

    public SettingService(SettingRepository settings, DatedSettingRepository datedRepo, DatedSettings dated,
                          UserRoleRepository roles, SheetService sheets, Rollup rollup, ApplicationEventPublisher events) {
        this.datedRepo = datedRepo;
        this.dated = dated;
        this.rollup = rollup;
        this.settings = settings;
        this.roles = roles;
        this.sheets = sheets;
        this.events = events;
    }

    /** A setting's value — for a dated setting, the one in force on the sheet's today; empty when blank or never set
     *  (for a dated setting: nothing recorded on or before today). */
    @Transactional(readOnly = true)
    public Optional<String> value(String sheetId, String key) {
        if (Setting.isDated(key)) return dated.today(sheetId, key);
        return settings.findById(new Setting.Key(sheetId, key)).map(Setting::getValue);
    }

    /** Every value recorded for the dated settings, by key, oldest from-date first. */
    @Transactional(readOnly = true)
    public List<DatedSetting> history(String sheetId) {
        return datedRepo.findBySheetIdOrderByKeyAscFromDateAsc(sheetId);
    }

    /** The clerk limit in force on the sheet's today; empty when there is none. */
    @Transactional(readOnly = true)
    public Optional<BigDecimal> clerkLimit(String sheetId) {
        return value(sheetId, Setting.CLERK_LIMIT).map(BigDecimal::new);
    }

    /** The proof threshold in force on {@code date}; empty when there is none. */
    @Transactional(readOnly = true)
    public Optional<BigDecimal> proofThreshold(String sheetId, java.time.LocalDate date) {
        return dated.on(sheetId, Setting.PROOF_THRESHOLD, date).map(BigDecimal::new);
    }

    /** The period-numbering-from date; empty when blank (off). */
    @Transactional(readOnly = true)
    public Optional<java.time.LocalDate> periodNumberingFrom(String sheetId) {
        return value(sheetId, Setting.PERIOD_NUMBERING_FROM).filter(v -> !v.isBlank()).map(java.time.LocalDate::parse);
    }

    /** The grace days; empty when blank (off). */
    @Transactional(readOnly = true)
    public Optional<Integer> graceDays(String sheetId) {
        return value(sheetId, Setting.GRACE_DAYS).filter(v -> !v.isBlank()).map(Integer::valueOf);
    }

    /** Save a setting (null: blank); recorded even when the value is unchanged. A dated setting is recorded from
     *  {@code from} (null: the sheet's today), keeping the values recorded from other dates and replacing one recorded
     *  from the same date; {@code from} is ignored for an undated setting. A change of the floor moves live dues, so the
     *  roll-up figures it moved are audited after it. */
    @Transactional
    public void set(String sheetId, String user, String key, String value, java.time.LocalDate from) {
        sheets.load(sheetId, user);
        Rollup.Snapshot before = rollup.snapshot(sheetId);
        if (Setting.isDated(key)) {
            java.time.LocalDate on = from != null ? from : sheets.today(sheetId);
            DatedSetting d = datedRepo.findById(new DatedSetting.Key(sheetId, key, on))
                    .orElseGet(() -> new DatedSetting(sheetId, key, on, value));
            d.setValue(value);
            datedRepo.saveAndFlush(d);
            events.publishEvent(SettingChanged.setting(user, sheetId, key, value, from));
        } else {
            Setting s = settings.findById(new Setting.Key(sheetId, key)).orElseGet(() -> new Setting(sheetId, key, value));
            s.setValue(value);
            settings.saveAndFlush(s);
            events.publishEvent(SettingChanged.setting(user, sheetId, key, value, null));
        }
        rollup.audit(sheetId, user, before);
    }

    /** Whether the user's role may take {@code action} on the sheet, by its permission setting (blank: the standing rule). */
    @Transactional(readOnly = true)
    public boolean may(String sheetId, String user, String action) {
        Role role = roleOf(sheetId, user);
        if (!role.mayChange()) return false;
        java.util.Set<Role> allowed = value(sheetId, Setting.permOf(action)).filter(v -> !v.isBlank())
                .map(v -> {
                    java.util.Set<Role> rs = java.util.EnumSet.noneOf(Role.class);
                    for (String part : v.split(",")) Role.of(part.trim()).ifPresent(rs::add);
                    return rs;
                })
                .orElseGet(() -> Setting.standingRoles(action));
        return allowed.contains(role);
    }

    /** Refused (403, nothing written) unless the user's role may take {@code action}. */
    @Transactional(readOnly = true)
    public void requireMay(String sheetId, String user, String action) {
        if (!may(sheetId, user, action)) {
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.FORBIDDEN,
                    "the user's role may not " + action);
        }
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
