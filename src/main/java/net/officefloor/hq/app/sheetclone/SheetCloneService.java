package net.officefloor.hq.app.sheetclone;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.access.AccessService;
import net.officefloor.hq.app.access.Role;
import net.officefloor.hq.app.access.SheetPermission;
import net.officefloor.hq.app.access.SheetPermissionRepository;
import net.officefloor.hq.app.access.SheetRole;
import net.officefloor.hq.app.access.SheetRoleRepository;
import net.officefloor.hq.app.asof.SnapshotService;
import net.officefloor.hq.app.claim.ClaimService;
import net.officefloor.hq.app.claim.SheetTag;
import net.officefloor.hq.app.claim.SheetTagRepository;
import net.officefloor.hq.app.holiday.Holiday;
import net.officefloor.hq.app.holiday.HolidayRepository;
import net.officefloor.hq.app.patron.Patron;
import net.officefloor.hq.app.patron.PatronRepository;
import net.officefloor.hq.app.period.Period;
import net.officefloor.hq.app.period.PeriodRepository;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonAlias;
import net.officefloor.hq.app.person.PersonAliasRepository;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.pool.Pool;
import net.officefloor.hq.app.pool.PoolMember;
import net.officefloor.hq.app.pool.PoolMemberRepository;
import net.officefloor.hq.app.pool.PoolRepository;
import net.officefloor.hq.app.rate.Rate;
import net.officefloor.hq.app.rate.RateChange;
import net.officefloor.hq.app.rate.RateChangeRepository;
import net.officefloor.hq.app.rate.RateRepository;
import net.officefloor.hq.app.rate.RateVersion;
import net.officefloor.hq.app.rate.RateVersionRepository;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.DatedSetting;
import net.officefloor.hq.app.sheet.DatedSettingChange;
import net.officefloor.hq.app.sheet.DatedSettingChangeRepository;
import net.officefloor.hq.app.sheet.DatedSettingRepository;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetNotFoundException;
import net.officefloor.hq.app.sheet.SheetRepository;
import net.officefloor.hq.app.template.ClaimTemplate;
import net.officefloor.hq.app.template.ClaimTemplateRepository;
import net.officefloor.hq.app.voidreason.VoidReason;
import net.officefloor.hq.app.voidreason.VoidReasonRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * A steward clones the sheet to another, never-used id. The clone gets this sheet's today, settings
 * (dated and undated, and who may take each action), roles, rates, holidays, void reasons, templates,
 * tags used, people (grades, terms, contacts, aliases, holds, retirements, patrons), pools, periods
 * (all open) and claims (see {@link ClaimService#cloneAll}). Statements, watches, delegations, claim
 * comments and fixed period totals are not copied. This sheet writes SHEET_CLONE_MADE to=<id>; the
 * clone starts with SHEET_CLONED from=<id>, then its ROLLUP line for every person and its TOTALS.
 */
@Service
public class SheetCloneService {

    private final SheetRepository sheets;
    private final DatedSettingRepository dated;
    private final DatedSettingChangeRepository datedChanges;
    private final SheetPermissionRepository permissions;
    private final SheetRoleRepository roles;
    private final RateRepository rates;
    private final RateChangeRepository rateChanges;
    private final RateVersionRepository rateVersions;
    private final HolidayRepository holidays;
    private final VoidReasonRepository voidReasons;
    private final ClaimTemplateRepository templates;
    private final SheetTagRepository tags;
    private final PersonRepository people;
    private final PersonAliasRepository aliases;
    private final PatronRepository patrons;
    private final PoolRepository pools;
    private final PoolMemberRepository poolMembers;
    private final PeriodRepository periods;
    private final ClaimService claims;
    private final AccessService access;
    private final RollupService rollup;
    private final SnapshotService snapshots;
    private final Audit audit;
    private final net.officefloor.hq.app.grade.SheetGradeRepository grades;

    public SheetCloneService(SheetRepository sheets, DatedSettingRepository dated,
            DatedSettingChangeRepository datedChanges, SheetPermissionRepository permissions,
            SheetRoleRepository roles, RateRepository rates, RateChangeRepository rateChanges,
            RateVersionRepository rateVersions, HolidayRepository holidays, VoidReasonRepository voidReasons, ClaimTemplateRepository templates,
            SheetTagRepository tags, PersonRepository people, PersonAliasRepository aliases,
            PatronRepository patrons, PoolRepository pools, PoolMemberRepository poolMembers,
            PeriodRepository periods, ClaimService claims, AccessService access, RollupService rollup,
            SnapshotService snapshots, Audit audit, net.officefloor.hq.app.grade.SheetGradeRepository grades) {
        this.grades = grades;
        this.sheets = sheets;
        this.dated = dated;
        this.datedChanges = datedChanges;
        this.permissions = permissions;
        this.roles = roles;
        this.rates = rates;
        this.rateChanges = rateChanges;
        this.rateVersions = rateVersions;
        this.holidays = holidays;
        this.voidReasons = voidReasons;
        this.templates = templates;
        this.tags = tags;
        this.people = people;
        this.aliases = aliases;
        this.patrons = patrons;
        this.pools = pools;
        this.poolMembers = poolMembers;
        this.periods = periods;
        this.claims = claims;
        this.access = access;
        this.rollup = rollup;
        this.snapshots = snapshots;
        this.audit = audit;
    }

    /** Clones the sheet to the id {@code to}; returns the clone's id as kept. */
    @Transactional
    public String cloneSheet(String sheet, String user, String to) {
        Sheet from = sheets.findForUpdate(sheet).orElseThrow(() -> new SheetNotFoundException(sheet));
        String by = user.strip();
        if (access.roleOf(sheet, by) != Role.steward) {
            throw new SheetCloneRefusedException("Only a steward may clone the sheet");
        }
        String target = to == null ? "" : to.strip();
        if (target.isEmpty()) {
            throw new SheetCloneRefusedException("Name the sheet to clone to");
        }
        if (sheets.existsById(target)) {
            throw new SheetCloneRefusedException("Sheet " + target + " is already in use");
        }
        try {
            sheets.saveAndFlush(from.cloneAs(target, by));
        } catch (DataIntegrityViolationException raced) {
            throw new SheetCloneRefusedException("Sheet " + target + " is already in use");
        }
        sheets.findForUpdate(target);
        // the clone as it starts, so a date before it shows the empty sheet
        snapshots.take(target, LocalDate.of(1, 1, 1));

        audit.recordOnCommit("SHEET_CLONED sheet=" + target + " by=" + by + " from=" + sheet);
        copy(sheet, target);
        rollup.recordAll(target, by);
        audit.recordOnCommit("SHEET_CLONE_MADE sheet=" + sheet + " by=" + by + " to=" + target);
        return target;
    }

    private void copy(String sheet, String target) {
        // settings, roles, rates, holidays, void reasons, templates, tags used
        for (DatedSetting s : dated.findBySheetIdOrderByFromAsc(sheet)) {
            dated.save(new DatedSetting(target, s.getKey(), s.getFrom(), s.getValue()));
        }
        for (DatedSettingChange c : datedChanges.findBySheetIdOrderByIdAsc(sheet)) {
            datedChanges.save(new DatedSettingChange(target, c.getKey(), c.getFrom(), c.getValue(), c.getSetOn()));
        }
        for (SheetPermission p : permissions.findBySheetId(sheet)) {
            permissions.save(new SheetPermission(target, p.getAction(), p.getRoles()));
        }
        for (SheetRole r : roles.findBySheetIdOrderByUserName(sheet)) {
            roles.save(new SheetRole(target, r.getUserName(), r.getRole()));
        }
        for (net.officefloor.hq.app.grade.SheetGrade g : grades.findBySheetIdOrderByIdAsc(sheet)) {
            grades.save(new net.officefloor.hq.app.grade.SheetGrade(target, g.getGrade()));
        }
        for (Rate r : rates.findBySheetId(sheet).stream()
                .sorted(java.util.Comparator.comparing(Rate::getId)).toList()) {
            Rate copy = rates.save(Rate.withVersion(target, r.getGrade(), r.getFrom(), r.getTo(), r.getPct(),
                    r.getVersion()));
            for (RateVersion v : rateVersions.findByRateIdOrderByVersionAsc(r.getId())) {
                rateVersions.save(new RateVersion(copy.getId(), v.getVersion(), v.getPct(), v.getTo()));
            }
        }
        for (RateChange c : rateChanges.findBySheetIdOrderByIdAsc(sheet)) {
            rateChanges.save(new RateChange(target, c.getGrade(), c.getFrom(), c.getTo(), c.getPct(), c.getSetOn(),
                    c.getForwardSeq()));
        }
        for (Holiday h : holidays.findBySheetIdOrderByDayAsc(sheet)) {
            holidays.save(new Holiday(target, h.getDay()));
        }
        for (VoidReason v : voidReasons.findBySheetIdOrderByIdAsc(sheet)) {
            voidReasons.save(new VoidReason(target, v.getReason()));
        }
        for (ClaimTemplate t : templates.findBySheetIdOrderByNameAsc(sheet)) {
            templates.save(new ClaimTemplate(target, t.getName(), t.getAmount(), t.getNote()));
        }
        for (SheetTag t : tags.findBySheetIdOrderByTagAsc(sheet)) {
            tags.save(new SheetTag(target, t.getTag()));
        }

        // periods, all open
        for (Period p : periods.findBySheetIdOrderByFromAsc(sheet)) {
            periods.save(new Period(target, p.getName(), p.getFrom(), p.getTo(), p.getCap()));
        }

        // people, with their aliases and patrons
        Map<Long, Long> personIds = new LinkedHashMap<>();
        for (Person p : people.findBySheetIdOrderByPositionAscIdAsc(sheet)) {
            personIds.put(p.getId(), people.saveAndFlush(p.copyTo(target)).getId());
        }
        for (PersonAlias a : aliases.findBySheetIdOrderByAliasKeyAscIdAsc(sheet).stream()
                .sorted(java.util.Comparator.comparing(PersonAlias::getId)).toList()) {
            aliases.save(new PersonAlias(target, personIds.get(a.getPersonId()), a.getAlias()));
        }
        for (Patron p : patrons.findBySheetIdOrderByIdAsc(sheet)) {
            patrons.save(new Patron(target, personIds.get(p.getPersonId()), personIds.get(p.getPatronId())));
        }

        // pools and their members (people or other pools)
        List<Pool> own = pools.findBySheetIdOrderByIdAsc(sheet);
        Map<Long, Long> poolIds = new HashMap<>();
        for (Pool p : own) {
            poolIds.put(p.getId(), pools.saveAndFlush(new Pool(target, p.getName())).getId());
        }
        if (!own.isEmpty()) {
            for (PoolMember m : poolMembers.findByPoolIdInOrderByIdAsc(poolIds.keySet())) {
                PoolMember copy = m.getMemberPoolId() != null
                        ? PoolMember.ofPool(poolIds.get(m.getPoolId()), poolIds.get(m.getMemberPoolId()), m.getShare())
                        : new PoolMember(poolIds.get(m.getPoolId()), personIds.get(m.getPersonId()), m.getShare());
                copy.setDates(m.getFromDate(), m.getToDate());
                poolMembers.save(copy);
            }
        }
        dated.flush();
        datedChanges.flush();
        permissions.flush();
        roles.flush();
        rates.flush();
        rateChanges.flush();
        holidays.flush();
        voidReasons.flush();
        templates.flush();
        tags.flush();
        periods.flush();
        aliases.flush();
        patrons.flush();
        poolMembers.flush();

        claims.cloneAll(sheet, target, personIds);
    }
}
