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
    private final DelegationRepository delegations;
    private final SheetService sheets;
    private final Rollup rollup;
    private final ApplicationEventPublisher events;
    private final SheetParentRepository parents;
    private final net.officefloor.hq.app.people.GradeRetiredRepository retiredGrades;
    private final PolicyVersionRepository policies;

    public SettingService(SettingRepository settings, DatedSettingRepository datedRepo, DatedSettings dated,
                          UserRoleRepository roles, DelegationRepository delegations, SheetService sheets, Rollup rollup,
                          ApplicationEventPublisher events, SheetParentRepository parents,
                          net.officefloor.hq.app.people.GradeRetiredRepository retiredGrades,
                          PolicyVersionRepository policies) {
        this.policies = policies;
        this.retiredGrades = retiredGrades;
        this.parents = parents;
        this.delegations = delegations;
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
        if (Setting.PARENT.equals(key)) return parents.parentOf(sheetId);
        return settings.findById(new Setting.Key(sheetId, key)).map(Setting::getValue);
    }

    /** The sheet's descendants: the sheets naming it as their parent, theirs, and so on; nearest first. */
    @Transactional(readOnly = true)
    public List<String> descendants(String sheetId) {
        return parents.descendantsOf(sheetId);
    }

    /** The other sheets of the sheet's tree: its ancestors (parent, the parent's parent, and so on), then its
     *  descendants; each once, never the sheet itself. */
    @Transactional(readOnly = true)
    public List<String> tree(String sheetId) {
        java.util.LinkedHashSet<String> seen = new java.util.LinkedHashSet<>();
        seen.add(sheetId);
        for (Optional<String> at = parents.parentOf(sheetId); at.isPresent() && seen.add(at.get());
             at = parents.parentOf(at.get())) {
        }
        seen.addAll(parents.descendantsOf(sheetId));
        seen.remove(sheetId);
        return List.copyOf(seen);
    }

    /** Every value recorded for the dated settings, by key, oldest from-date first. */
    @Transactional(readOnly = true)
    public List<DatedSetting> history(String sheetId) {
        return datedRepo.findBySheetIdOrderByKeyAscFromDateAsc(sheetId);
    }

    /** The sheet's policy versions, oldest first. */
    @Transactional(readOnly = true)
    public List<PolicyVersion> policyVersions(String sheetId) {
        return policies.findBySheetIdOrderByNumberAsc(sheetId);
    }

    /** The clerk limit in force on {@code date} (a claim's date) for a claim of a person of {@code grade}: the grade's
     *  own limit in force on that date when one is set, else the sheet's; empty when there is none. */
    @Transactional(readOnly = true)
    public Optional<BigDecimal> clerkLimit(String sheetId, net.officefloor.hq.app.people.Grade grade, java.time.LocalDate date) {
        if (grade != null) {
            Optional<String> own = dated.on(sheetId, Setting.clerkLimitOf(grade), date).filter(v -> !v.isBlank());
            if (own.isPresent()) return own.map(BigDecimal::new);
        }
        return dated.on(sheetId, Setting.CLERK_LIMIT, date).filter(v -> !v.isBlank()).map(BigDecimal::new);
    }

    /** The proof threshold in force on {@code date} for a claim of a person of {@code grade}: the grade's own threshold
     *  in force on that date when one is set, else the sheet's; empty when there is none. */
    @Transactional(readOnly = true)
    public Optional<BigDecimal> proofThreshold(String sheetId, net.officefloor.hq.app.people.Grade grade, java.time.LocalDate date) {
        if (grade != null) {
            Optional<String> own = dated.on(sheetId, Setting.proofThresholdOf(grade), date).filter(v -> !v.isBlank());
            if (own.isPresent()) return own.map(BigDecimal::new);
        }
        return dated.on(sheetId, Setting.PROOF_THRESHOLD, date).map(BigDecimal::new);
    }

    /** The note threshold in force on {@code date}; empty when there is none. */
    @Transactional(readOnly = true)
    public Optional<BigDecimal> noteThreshold(String sheetId, java.time.LocalDate date) {
        return dated.on(sheetId, Setting.NOTE_THRESHOLD, date).map(BigDecimal::new);
    }

    /** The review threshold in force on {@code date}; empty when there is none. */
    @Transactional(readOnly = true)
    public Optional<BigDecimal> reviewThreshold(String sheetId, java.time.LocalDate date) {
        return dated.on(sheetId, Setting.REVIEW_THRESHOLD, date).filter(v -> !v.isBlank()).map(BigDecimal::new);
    }

    /** The period-numbering-from date; empty when blank (off). */
    @Transactional(readOnly = true)
    public Optional<java.time.LocalDate> periodNumberingFrom(String sheetId) {
        return value(sheetId, Setting.PERIOD_NUMBERING_FROM).filter(v -> !v.isBlank()).map(java.time.LocalDate::parse);
    }

    /** The entry date; empty when blank (off). */
    @Transactional(readOnly = true)
    public Optional<java.time.LocalDate> entryDate(String sheetId) {
        return value(sheetId, Setting.ENTRY_DATE).filter(v -> !v.isBlank()).map(java.time.LocalDate::parse);
    }

    /** The proof kinds listed (each receipt or photo); empty when blank (none). */
    @Transactional(readOnly = true)
    public List<String> proofKinds(String sheetId) {
        return value(sheetId, Setting.PROOF_KINDS).filter(v -> !v.isBlank())
                .map(v -> List.of(v.split(","))).orElse(List.of());
    }

    /** The sheet's default grade (A unless set, or when the grade set is retired). */
    @Transactional(readOnly = true)
    public net.officefloor.hq.app.people.Grade defaultGrade(String sheetId) {
        var grade = net.officefloor.hq.app.people.Grade.valueOf(value(sheetId, Setting.DEFAULT_GRADE)
                .filter(v -> !v.isBlank()).orElse(Setting.DEFAULT_DEFAULT_GRADE));
        if (retiredGrades.existsBySheetIdAndGrade(sheetId, grade)) {
            return net.officefloor.hq.app.people.Grade.valueOf(Setting.DEFAULT_DEFAULT_GRADE);
        }
        return grade;
    }

    /** The fiscal year start month, 1 to 12 (1 unless set). */
    @Transactional(readOnly = true)
    public int fiscalStartMonth(String sheetId) {
        return Integer.parseInt(value(sheetId, Setting.FISCAL_START_MONTH).filter(v -> !v.isBlank())
                .orElse(Setting.DEFAULT_FISCAL_START_MONTH));
    }

    /** The escalation gap in days; empty when blank (off). */
    @Transactional(readOnly = true)
    public Optional<Integer> escalateAfter(String sheetId) {
        return value(sheetId, Setting.ESCALATE_AFTER).filter(v -> !v.isBlank()).map(Integer::valueOf);
    }

    /** The maximum open claims per person; empty when blank (none). */
    @Transactional(readOnly = true)
    public Optional<Integer> maxOpen(String sheetId) {
        return value(sheetId, Setting.MAX_OPEN).filter(v -> !v.isBlank()).map(Integer::valueOf);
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
            if (Setting.isPolicy(key)) {
                policies.saveAndFlush(new PolicyVersion(sheetId, policies.currentOf(sheetId) + 1, key, on, value));
            }
            events.publishEvent(SettingChanged.setting(user, sheetId, key, value, from));
        } else {
            Setting s = settings.findById(new Setting.Key(sheetId, key)).orElseGet(() -> new Setting(sheetId, key, value));
            s.setValue(value);
            settings.saveAndFlush(s);
            events.publishEvent(SettingChanged.setting(user, sheetId, key, value, null));
        }
        rollup.audit(sheetId, user, before);
    }

    /** Set the sheet's parent (null: none). Refused (400, nothing written) when it is the sheet itself, a sheet that
     *  has never been loaded, or a sheet that has this sheet as an ancestor. */
    @Transactional
    public void setParent(String sheetId, String user, String parent) {
        if (parent != null) {
            if (parent.equals(sheetId)) {
                throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST,
                        "a sheet cannot be its own parent");
            }
            if (!sheets.exists(parent)) {
                throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST,
                        "no such sheet");
            }
            java.util.Set<String> seen = new java.util.HashSet<>();
            for (Optional<String> at = Optional.of(parent); at.isPresent() && seen.add(at.get()); at = parents.parentOf(at.get())) {
                if (at.get().equals(sheetId)) {
                    throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST,
                            "the parent has this sheet as an ancestor");
                }
            }
        }
        sheets.load(sheetId, user);
        Rollup.Snapshot before = rollup.snapshot(sheetId);
        if (parent == null) {
            parents.findById(sheetId).ifPresent(parents::delete);
            parents.flush();
        } else {
            SheetParent p = parents.findById(sheetId).orElseGet(() -> new SheetParent(sheetId, parent));
            p.setParentId(parent);
            parents.saveAndFlush(p);
        }
        events.publishEvent(SettingChanged.setting(user, sheetId, Setting.PARENT, parent, null));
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
        return allowed.contains(role.acting());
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

    /** A user name's role on the sheet: a steward while a delegation to it covers the sheet's today; otherwise the
     *  role assigned to it, a clerk unless assigned otherwise. */
    @Transactional(readOnly = true)
    public Role roleOf(String sheetId, String userName) {
        if (delegatorOf(sheetId, userName).isPresent()) return Role.STEWARD;
        return assignedRoleOf(sheetId, userName);
    }

    /** A user name's role on the sheet as it was on {@code date}: a steward while a delegation to it covers that date;
     *  otherwise the role assigned to it. */
    @Transactional(readOnly = true)
    public Role roleOn(String sheetId, String userName, java.time.LocalDate date) {
        boolean delegated = delegations.findBySheetIdAndUserNameOrderByIdDesc(sheetId, userName).stream()
                .anyMatch(d -> d.covers(date));
        return delegated ? Role.STEWARD : assignedRoleOf(sheetId, userName);
    }

    /** The role assigned to a user name on the sheet (not counting a delegation): a clerk unless assigned otherwise. */
    @Transactional(readOnly = true)
    public Role assignedRoleOf(String sheetId, String userName) {
        return roles.findById(new UserRole.Key(sheetId, userName)).map(UserRole::getRole).orElse(Role.CLERK);
    }

    /** The steward whose role the user name acts in on the sheet's today (the latest delegation covering it); empty
     *  when no delegation covers it. */
    @Transactional(readOnly = true)
    public Optional<String> delegatorOf(String sheetId, String userName) {
        List<Delegation> found = delegations.findBySheetIdAndUserNameOrderByIdDesc(sheetId, userName);
        if (found.isEmpty()) return Optional.empty();
        java.time.LocalDate today = sheets.today(sheetId);
        return found.stream().filter(d -> d.covers(today)).map(Delegation::getDelegatedBy).findFirst();
    }

    /** The sheet's delegations, oldest first. */
    @Transactional(readOnly = true)
    public List<Delegation> delegations(String sheetId) {
        return delegations.findBySheetIdOrderByIdAsc(sheetId);
    }

    /** Delegate the steward role to a user name from {@code from} to {@code to}, inclusive (null: the sheet's today).
     *  Refused (403) unless the user is assigned the steward role; refused (400) when the to-date is before the from-date. */
    @Transactional
    public Delegation delegate(String sheetId, String user, String userName, java.time.LocalDate from, java.time.LocalDate to) {
        sheets.load(sheetId, user);
        if (assignedRoleOf(sheetId, user) != Role.STEWARD) {
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.FORBIDDEN,
                    "only a steward may delegate the steward role");
        }
        java.time.LocalDate today = sheets.today(sheetId);
        java.time.LocalDate start = from != null ? from : today;
        java.time.LocalDate end = to != null ? to : today;
        if (end.isBefore(start)) {
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST,
                    "the to-date is before the from-date");
        }
        Delegation saved = delegations.saveAndFlush(new Delegation(sheetId, userName, user, start, end));
        events.publishEvent(SettingChanged.delegated(user, saved));
        return saved;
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
