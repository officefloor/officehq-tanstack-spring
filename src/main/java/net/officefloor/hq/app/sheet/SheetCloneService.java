package net.officefloor.hq.app.sheet;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.access.AccessService;
import net.officefloor.hq.app.access.ActionRefusedException;
import net.officefloor.hq.app.access.Permission;
import net.officefloor.hq.app.access.PermissionRepository;
import net.officefloor.hq.app.access.Role;
import net.officefloor.hq.app.access.RoleAssignment;
import net.officefloor.hq.app.access.RoleRepository;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimLogEntry;
import net.officefloor.hq.app.claim.ClaimLogRepository;
import net.officefloor.hq.app.claim.ClaimRepository;
import net.officefloor.hq.app.claim.ClaimStatus;
import net.officefloor.hq.app.claim.SheetTag;
import net.officefloor.hq.app.claim.SheetTagRepository;
import net.officefloor.hq.app.claim.VoidReason;
import net.officefloor.hq.app.claim.VoidReasonRepository;
import net.officefloor.hq.app.holiday.Holiday;
import net.officefloor.hq.app.holiday.HolidayRepository;
import net.officefloor.hq.app.period.Period;
import net.officefloor.hq.app.period.PeriodRepository;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonPatron;
import net.officefloor.hq.app.person.PersonPatronRepository;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.pool.Pool;
import net.officefloor.hq.app.pool.PoolMember;
import net.officefloor.hq.app.pool.PoolMemberRepository;
import net.officefloor.hq.app.pool.PoolRepository;
import net.officefloor.hq.app.rate.Rate;
import net.officefloor.hq.app.rate.RateRepository;
import net.officefloor.hq.app.rate.RateVersion;
import net.officefloor.hq.app.rate.RateVersionRepository;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.setting.DatedSetting;
import net.officefloor.hq.app.setting.DatedSettingRepository;
import net.officefloor.hq.app.template.ClaimTemplate;
import net.officefloor.hq.app.template.ClaimTemplateRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * A steward's clone of a sheet to another, never used, id. The clone takes the sheet's today,
 * settings, roles, added grades, rates, holidays, void reasons, templates, people (grades, terms, contacts,
 * aliases, holds, retirements, patrons), pools, periods (all open) and claims (status, frozen
 * figures, dates, notes, tags, logs). Claims that had a number are numbered afresh by the clone's
 * own numbering, in the order they were opened (by the sheet's today when each was opened, then by
 * the order they were added). Statements (and the figures they bound) are not copied.
 */
@Service
public class SheetCloneService {

    private final SheetRepository sheets;
    private final SheetService sheetService;
    private final AccessService access;
    private final RoleRepository roles;
    private final PermissionRepository permissions;
    private final DatedSettingRepository settings;
    private final net.officefloor.hq.app.setting.PolicyVersionRepository policyVersions;
    private final RateRepository rates;
    private final RateVersionRepository rateVersions;
    private final HolidayRepository holidays;
    private final VoidReasonRepository voidReasons;
    private final ClaimTemplateRepository templates;
    private final PersonRepository people;
    private final PersonPatronRepository patrons;
    private final PoolRepository pools;
    private final PoolMemberRepository poolMembers;
    private final PeriodRepository periods;
    private final ClaimRepository claims;
    private final ClaimLogRepository logs;
    private final net.officefloor.hq.app.grade.SheetGradeRepository sheetGrades;
    private final SheetTagRepository sheetTags;
    private final RollupService rollup;
    private final Audit audit;

    public SheetCloneService(SheetRepository sheets, SheetService sheetService, AccessService access,
            RoleRepository roles, PermissionRepository permissions, DatedSettingRepository settings,
            RateRepository rates, HolidayRepository holidays, VoidReasonRepository voidReasons,
            ClaimTemplateRepository templates, PersonRepository people, PersonPatronRepository patrons,
            PoolRepository pools, PoolMemberRepository poolMembers, PeriodRepository periods,
            ClaimRepository claims, ClaimLogRepository logs, SheetTagRepository sheetTags,
            RollupService rollup, Audit audit, RateVersionRepository rateVersions,
            net.officefloor.hq.app.grade.SheetGradeRepository sheetGrades,
            net.officefloor.hq.app.setting.PolicyVersionRepository policyVersions) {
        this.policyVersions = policyVersions;
        this.sheetGrades = sheetGrades;
        this.rateVersions = rateVersions;
        this.sheets = sheets;
        this.sheetService = sheetService;
        this.access = access;
        this.roles = roles;
        this.permissions = permissions;
        this.settings = settings;
        this.rates = rates;
        this.holidays = holidays;
        this.voidReasons = voidReasons;
        this.templates = templates;
        this.people = people;
        this.patrons = patrons;
        this.pools = pools;
        this.poolMembers = poolMembers;
        this.periods = periods;
        this.claims = claims;
        this.logs = logs;
        this.sheetTags = sheetTags;
        this.rollup = rollup;
        this.audit = audit;
    }

    /** Clone sheet `sheetId` to `toSheetId`; returns the clone's id. Refused (writing nothing) for
     *  anyone but a steward, and for an id that is blank or already used. */
    @Transactional
    public String cloneSheet(String sheetId, String user, String toSheetId) {
        String by = user.trim();
        Sheet from = sheets.findById(sheetId).orElseThrow(() -> new SheetNotFoundException(sheetId));
        if (access.roleOf(sheetId, by) != Role.steward) {
            throw new ActionRefusedException("Only a steward may clone the sheet");
        }
        String to = toSheetId == null ? "" : toSheetId.trim();
        if (to.isEmpty()) {
            throw new InvalidCloneException("Give the id of the sheet to clone to");
        }
        if (sheets.existsById(to)) {
            throw new InvalidCloneException("Sheet " + to + " is already in use");
        }
        try {
            sheets.saveAndFlush(from.cloneTo(to, by));
        } catch (DataIntegrityViolationException raced) {
            throw new InvalidCloneException("Sheet " + to + " is already in use");
        }

        // settings, roles and the sheet's lists
        for (DatedSetting s : settings.findBySheetId(sheetId)) {
            settings.save(new DatedSetting(to, s.getKey(), s.getFrom(), s.getValue()));
        }
        for (net.officefloor.hq.app.setting.PolicyVersion v : policyVersions.findBySheetIdOrderByNumberAsc(sheetId)) {
            policyVersions.save(new net.officefloor.hq.app.setting.PolicyVersion(to, v.getNumber(), v.getKey(),
                    v.getFrom(), v.getValue()));
        }
        for (Permission p : permissions.findBySheetId(sheetId)) {
            permissions.save(new Permission(to, p.getAction(), p.getRoles()));
        }
        for (RoleAssignment r : roles.findBySheetIdOrderByUserAsc(sheetId)) {
            roles.save(new RoleAssignment(to, r.getUser(), r.getRole()));
        }
        for (net.officefloor.hq.app.grade.SheetGrade g : sheetGrades.findBySheetIdOrderByIdAsc(sheetId)) {
            sheetGrades.save(new net.officefloor.hq.app.grade.SheetGrade(to, g.getGrade()));
        }
        for (Rate r : rates.findBySheetIdOrderByGradeAsc(sheetId).stream()
                .sorted(Comparator.comparing(Rate::getId)).toList()) {
            Rate copy = new Rate(to, r.getGrade(), r.getFrom(), r.getTo(), r.getPct());
            copy.setVersion(r.getVersion());
            copy.setForwardAfter(r.getForwardAfter());
            copy = rates.save(copy);
            for (RateVersion v : rateVersions.findByRateIdOrderByVersionAsc(r.getId())) {
                rateVersions.save(new RateVersion(to, copy.getId(), v.getVersion(), v.getPct(), v.getTo()));
            }
        }
        for (Holiday h : holidays.findBySheetIdOrderByDateAsc(sheetId)) {
            holidays.save(new Holiday(to, h.getDate()));
        }
        for (VoidReason v : voidReasons.findBySheetIdOrderByIdAsc(sheetId)) {
            voidReasons.save(new VoidReason(to, v.getReason()));
        }
        for (ClaimTemplate t : templates.findBySheetIdOrderByNameAsc(sheetId)) {
            templates.save(new ClaimTemplate(to, t.getName(), t.getAmount(), t.getNote()));
        }
        for (SheetTag t : sheetTags.findBySheetIdOrderByTagAsc(sheetId)) {
            sheetTags.save(new SheetTag(to, t.getTag()));
        }
        // periods, all open
        for (Period p : periods.findBySheetIdOrderByFromAsc(sheetId).stream()
                .sorted(Comparator.comparing(Period::getId)).toList()) {
            periods.save(new Period(to, p.getName(), p.getFrom(), p.getTo(), p.getCap()));
        }
        sheets.flush();

        // people, in the order they were added, then their patrons
        Map<Long, Long> personOf = new HashMap<>();
        List<Person> folk = people.findBySheetIdOrderByListPositionAscIdAsc(sheetId);
        for (Person p : folk.stream().sorted(Comparator.comparing(Person::getId)).toList()) {
            personOf.put(p.getId(), people.saveAndFlush(p.cloneTo(to)).getId());
        }
        for (PersonPatron pp : patrons.findBySheetIdOrderByIdAsc(sheetId)) {
            patrons.save(new PersonPatron(to, personOf.get(pp.getPersonId()), personOf.get(pp.getPatronId())));
        }
        patrons.flush();

        // pools, then their members (people and pools)
        Map<Long, Long> poolOf = new HashMap<>();
        for (Pool p : pools.findBySheetIdOrderByIdAsc(sheetId)) {
            poolOf.put(p.getId(), pools.saveAndFlush(new Pool(to, p.getName())).getId());
        }
        for (PoolMember m : poolMembers.findBySheetIdOrderByIdAsc(sheetId)) {
            PoolMember copy = m.getMemberPoolId() != null
                    ? PoolMember.ofPool(to, poolOf.get(m.getPoolId()), poolOf.get(m.getMemberPoolId()), m.getShare())
                    : new PoolMember(to, poolOf.get(m.getPoolId()), personOf.get(m.getPersonId()), m.getShare());
            copy.setDates(m.getFromDate(), m.getToDate());
            poolMembers.save(copy);
        }
        poolMembers.flush();

        // claims: the day each was opened, from its log
        List<Claim> listed = new ArrayList<>(claims.findBySheetIdOrderByListOrderDescIdDesc(sheetId));
        java.util.Collections.reverse(listed);
        Map<Long, List<ClaimLogEntry>> logsOf = new HashMap<>();
        Map<Long, LocalDate> openedOn = new HashMap<>();
        for (Claim c : listed) {
            List<ClaimLogEntry> entries = logs.findBySheetIdAndClaimIdOrderByIdAsc(sheetId, c.getId());
            logsOf.put(c.getId(), entries);
            entries.stream().filter(e -> e.getStatus() == ClaimStatus.OPEN).findFirst()
                    .ifPresent(e -> openedOn.put(c.getId(), e.getOn()));
        }
        Map<Long, Integer> place = new HashMap<>();
        for (int i = 0; i < folk.size(); i++) {
            place.put(folk.get(i).getId(), i);
        }

        // numbers given afresh by the clone's numbering, in the order the claims were opened
        Map<String, String> renumbered = new LinkedHashMap<>();
        Map<Long, String> numberOf = new HashMap<>();
        List<Claim> numbered = listed.stream().filter(c -> c.getNumber() != null)
                .sorted(Comparator.comparing((Claim c) -> openedOn.get(c.getId()),
                        Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(c -> place.getOrDefault(c.getPersonId(), Integer.MAX_VALUE))
                        .thenComparing(Claim::getId))
                .toList();
        for (Claim c : numbered) {
            String number = sheetService.nextClaimNumber(to, c.getPeriodDate());
            numberOf.put(c.getId(), number);
            renumbered.put(c.getNumber(), number);
        }
        for (Claim c : listed) {
            Claim made = c.transferTo(to, personOf.get(c.getPersonId()), claims.nextListOrder(),
                    numberOf.get(c.getId()), n -> n == null ? null : renumbered.getOrDefault(n, n));
            // a clone's claim was added when the claim it copies was (for forward-only rates)
            made.setAddedMark(c.getAddedMark());
            Claim copy = claims.saveAndFlush(made);
            for (ClaimLogEntry e : logsOf.get(c.getId())) {
                logs.save(new ClaimLogEntry(to, copy.getId(), e.getStatus(), e.getBy(), e.getOn(), e.getDue()));
            }
        }
        logs.flush();

        audit.change("SHEET_CLONE_MADE", sheetId, by, "to=" + to);
        audit.change("SHEET_CLONED", to, by, "from=" + sheetId);
        rollup.recordAll(to, by);
        return to;
    }
}
