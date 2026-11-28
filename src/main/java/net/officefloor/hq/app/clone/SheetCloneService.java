package net.officefloor.hq.app.clone;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimLine;
import net.officefloor.hq.app.claim.ClaimLineRepository;
import net.officefloor.hq.app.claim.ClaimLogEntry;
import net.officefloor.hq.app.claim.ClaimLogRepository;
import net.officefloor.hq.app.claim.ClaimRepository;
import net.officefloor.hq.app.claim.ClaimService;
import net.officefloor.hq.app.claim.ClaimStatus;
import net.officefloor.hq.app.claim.SheetTag;
import net.officefloor.hq.app.claim.SheetTagRepository;
import net.officefloor.hq.app.grade.RetiredGrade;
import net.officefloor.hq.app.grade.RetiredGradeRepository;
import net.officefloor.hq.app.holiday.Holiday;
import net.officefloor.hq.app.holiday.HolidayRepository;
import net.officefloor.hq.app.period.Period;
import net.officefloor.hq.app.period.PeriodRepository;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonPatron;
import net.officefloor.hq.app.person.PersonPatronRepository;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.crew.Crew;
import net.officefloor.hq.app.crew.CrewMember;
import net.officefloor.hq.app.crew.CrewMemberRepository;
import net.officefloor.hq.app.crew.CrewRepository;
import net.officefloor.hq.app.pool.Pool;
import net.officefloor.hq.app.pool.PoolMember;
import net.officefloor.hq.app.pool.PoolMemberRepository;
import net.officefloor.hq.app.pool.PoolRepository;
import net.officefloor.hq.app.rate.Rate;
import net.officefloor.hq.app.rate.RateRepository;
import net.officefloor.hq.app.rate.RateVersion;
import net.officefloor.hq.app.rate.RateVersionRepository;
import net.officefloor.hq.app.role.Role;
import net.officefloor.hq.app.role.RoleService;
import net.officefloor.hq.app.role.SheetRole;
import net.officefloor.hq.app.role.SheetRoleRepository;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.SheetService;
import net.officefloor.hq.app.sheet.SheetSetting;
import net.officefloor.hq.app.sheet.SheetSettingRepository;
import net.officefloor.hq.app.template.ClaimTemplate;
import net.officefloor.hq.app.template.ClaimTemplateRepository;
import net.officefloor.hq.app.voidreason.VoidReason;
import net.officefloor.hq.app.voidreason.VoidReasonRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * A steward clones a sheet to another id never used: the clone starts with this sheet's today,
 * settings, roles, rates, holidays, retired grades, void reasons, templates, people, pools, crews, periods (all open) and
 * claims; statements are not copied.
 */
@Service
public class SheetCloneService {

    private final SheetService sheets;
    private final RoleService roles;
    private final SheetSettingRepository settings;
    private final SheetRoleRepository sheetRoles;
    private final RateRepository rates;
    private final RateVersionRepository rateVersions;
    private final HolidayRepository holidays;
    private final RetiredGradeRepository retiredGrades;
    private final VoidReasonRepository voidReasons;
    private final ClaimTemplateRepository templates;
    private final SheetTagRepository tags;
    private final PersonRepository people;
    private final PersonPatronRepository patrons;
    private final PoolRepository pools;
    private final PoolMemberRepository poolMembers;
    private final CrewRepository crews;
    private final CrewMemberRepository crewMembers;
    private final PeriodRepository periods;
    private final ClaimRepository claims;
    private final ClaimLogRepository logs;
    private final ClaimLineRepository lines;
    private final ClaimService claimService;
    private final RollupService rollup;
    private final Audit audit;
    private final net.officefloor.hq.app.sheet.PolicyVersionRepository policyVersions;

    public SheetCloneService(SheetService sheets, RoleService roles, SheetSettingRepository settings,
            SheetRoleRepository sheetRoles, RateRepository rates, RateVersionRepository rateVersions, HolidayRepository holidays,
            VoidReasonRepository voidReasons, ClaimTemplateRepository templates, SheetTagRepository tags,
            PersonRepository people, PersonPatronRepository patrons, PoolRepository pools,
            PoolMemberRepository poolMembers, CrewRepository crews, CrewMemberRepository crewMembers,
            PeriodRepository periods, ClaimRepository claims,
            ClaimLogRepository logs, ClaimLineRepository lines, ClaimService claimService, RollupService rollup,
            Audit audit, RetiredGradeRepository retiredGrades,
            net.officefloor.hq.app.sheet.PolicyVersionRepository policyVersions) {
        this.policyVersions = policyVersions;
        this.retiredGrades = retiredGrades;
        this.sheets = sheets;
        this.roles = roles;
        this.settings = settings;
        this.sheetRoles = sheetRoles;
        this.rates = rates;
        this.rateVersions = rateVersions;
        this.holidays = holidays;
        this.voidReasons = voidReasons;
        this.templates = templates;
        this.tags = tags;
        this.people = people;
        this.patrons = patrons;
        this.pools = pools;
        this.poolMembers = poolMembers;
        this.crews = crews;
        this.crewMembers = crewMembers;
        this.periods = periods;
        this.claims = claims;
        this.logs = logs;
        this.lines = lines;
        this.claimService = claimService;
        this.rollup = rollup;
        this.audit = audit;
    }

    /**
     * Clone the sheet to another id. Refused (409, nothing written) for anyone but a steward, and for
     * an id already used (this sheet's own among them) or none. Numbered claims are numbered afresh by
     * the clone's own numbering, in the order the originals were opened (by the sheet's today when each
     * was opened, then by the order they are added to the clone: person by person, each one's claims
     * in their listed order, oldest first). Writes SHEET_CLONE_MADE here, then on the clone
     * SHEET_CLONED with a ROLLUP line per person and its TOTALS.
     */
    @Transactional
    public void cloneSheet(String sheetId, String toSheet, String by) {
        if (roles.roleOf(sheetId, by) != Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "only a steward clones the sheet");
        }
        String to = toSheet == null ? "" : toSheet.trim();
        if (to.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "name the sheet to clone to");
        }
        if (to.equals(sheetId) || sheets.exists(to)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the other sheet is already used");
        }
        sheets.createClone(to, sheetId);

        for (SheetSetting s : settings.findBySheetIdOrderByKeyAscFromAsc(sheetId)) {
            SheetSetting copy = new SheetSetting(to, s.getKey(), s.getFrom());
            copy.setValue(s.getValue());
            settings.save(copy);
        }
        for (net.officefloor.hq.app.sheet.PolicyVersion v : policyVersions.findBySheetIdOrderByNumberAsc(sheetId)) {
            policyVersions.save(new net.officefloor.hq.app.sheet.PolicyVersion(to, v.getNumber(), v.getKey(), v.getFrom(), v.getValue()));
        }
        for (SheetRole r : sheetRoles.findBySheetIdOrderByUserNameAsc(sheetId)) {
            sheetRoles.save(new SheetRole(to, r.getUserName(), r.getRole()));
        }
        for (Rate r : rates.findBySheetIdOrderByGradeAscFromDateAsc(sheetId)) {
            Rate copy = new Rate(to, r.getGrade(), r.getPct(), r.getFromDate());
            copy.setToDate(r.getToDate());
            copy.setForward(r.getForwardSeq(), r.getEarlier());
            copy.setVersion(r.getVersion());
            Rate saved = rates.saveAndFlush(copy);
            for (RateVersion v : rateVersions.findByRateIdOrderByVersionAsc(r.getId())) {
                RateVersion keptCopy = new RateVersion(to, saved.getId(), v.getVersion(), v.getPct(), v.getToDate());
                keptCopy.setForward(v.getForwardSeq(), v.getEarlier());
                rateVersions.save(keptCopy);
            }
        }
        for (Holiday h : holidays.findBySheetIdOrderByDateAsc(sheetId)) {
            holidays.save(new Holiday(to, h.getDate()));
        }
        for (RetiredGrade g : retiredGrades.findBySheetIdOrderByGradeAsc(sheetId)) {
            retiredGrades.save(new RetiredGrade(to, g.getGrade()));
        }
        for (VoidReason v : voidReasons.findBySheetIdOrderByIdAsc(sheetId)) {
            voidReasons.save(new VoidReason(to, v.getReason()));
        }
        for (ClaimTemplate t : templates.findBySheetIdOrderByNameAsc(sheetId)) {
            templates.save(new ClaimTemplate(to, t.getName(), t.getAmount(), t.getNote()));
        }
        for (SheetTag t : tags.findBySheetIdOrderByTagAsc(sheetId)) {
            tags.save(new SheetTag(to, t.getTag()));
        }

        // people, in the order they were added (so the clone's figures list them alike)
        List<Person> originals = people.findBySheetIdOrderByPositionAscIdAsc(sheetId).stream()
                .sorted(Comparator.comparing(Person::getId)).toList();
        Map<Long, Long> personOf = new HashMap<>();
        for (Person p : originals) {
            personOf.put(p.getId(), people.saveAndFlush(p.cloneTo(to)).getId());
        }
        if (!originals.isEmpty()) {
            for (PersonPatron pp : patrons.findByPersonIdInOrderByIdAsc(personOf.keySet())) {
                Long person = personOf.get(pp.getPersonId());
                Long patron = personOf.get(pp.getPatronId());
                if (person != null && patron != null) {
                    patrons.save(new PersonPatron(person, patron));
                }
            }
        }

        // pools, then their members (people or other pools)
        Map<Long, Long> poolOf = new HashMap<>();
        for (Pool p : pools.findBySheetIdOrderByIdAsc(sheetId)) {
            poolOf.put(p.getId(), pools.saveAndFlush(new Pool(to, p.getName())).getId());
        }
        for (PoolMember m : poolMembers.findBySheetIdOrderByIdAsc(sheetId)) {
            Long pool = poolOf.get(m.getPoolId());
            if (pool == null) {
                continue;
            }
            PoolMember copy;
            if (m.getMemberPoolId() != null) {
                Long member = poolOf.get(m.getMemberPoolId());
                if (member == null) {
                    continue;
                }
                copy = PoolMember.ofPool(to, pool, member, m.getShare());
            } else {
                Long person = personOf.get(m.getPersonId());
                if (person == null) {
                    continue;
                }
                copy = new PoolMember(to, pool, person, m.getShare());
            }
            copy.setDates(m.getFromDate(), m.getToDate());
            poolMembers.save(copy);
        }

        // crews (with their leads), then their members
        Map<Long, Long> crewOf = new HashMap<>();
        for (Crew c : crews.findBySheetIdOrderByIdAsc(sheetId)) {
            Long lead = personOf.get(c.getLeadId());
            if (lead != null) {
                crewOf.put(c.getId(), crews.saveAndFlush(new Crew(to, c.getName(), lead)).getId());
            }
        }
        for (CrewMember m : crewMembers.findBySheetIdOrderByIdAsc(sheetId)) {
            Long crew = crewOf.get(m.getCrewId());
            Long person = personOf.get(m.getPersonId());
            if (crew != null && person != null) {
                crewMembers.save(new CrewMember(to, crew, person));
            }
        }

        // periods, all open
        for (Period p : periods.findBySheetIdOrderByFromDateAsc(sheetId)) {
            Period copy = new Period(to, p.getName(), p.getFromDate(), p.getToDate());
            copy.setCap(p.getCap());
            periods.save(copy);
        }
        settings.flush();
        sheetRoles.flush();
        rates.flush();
        holidays.flush();
        retiredGrades.flush();
        voidReasons.flush();
        templates.flush();
        tags.flush();
        patrons.flush();
        poolMembers.flush();
        crewMembers.flush();
        periods.flush();

        // claims, person by person, each one's claims in their listed order (oldest first), with their logs
        Map<Long, List<ClaimLogEntry>> logOf = new HashMap<>();
        for (ClaimLogEntry e : logs.findBySheetIdOrderByIdAsc(sheetId)) {
            logOf.computeIfAbsent(e.getClaimId(), k -> new ArrayList<>()).add(e);
        }
        Map<Long, List<ClaimLine>> lineOf = new HashMap<>();
        for (ClaimLine l : lines.findBySheetIdOrderByIdAsc(sheetId)) {
            lineOf.computeIfAbsent(l.getClaimId(), k -> new ArrayList<>()).add(l);
        }
        Map<Long, List<Claim>> claimsOf = new HashMap<>();
        for (Claim c : claims.findListedBySheetId(sheetId)) {
            claimsOf.computeIfAbsent(c.getPersonId(), k -> new ArrayList<>()).add(c);
        }
        Map<Claim, Claim> copyOf = new LinkedHashMap<>();
        for (Person p : originals) {
            List<Claim> theirs = new ArrayList<>(claimsOf.getOrDefault(p.getId(), List.of()));
            theirs.sort(Comparator.comparingLong(Claim::getListRank).thenComparing(Claim::getId));
            for (Claim c : theirs) {
                Claim copy = claims.saveAndFlush(c.cloneTo(to, personOf.get(p.getId())));
                copyOf.put(c, copy);
                for (ClaimLogEntry e : logOf.getOrDefault(c.getId(), List.of())) {
                    logs.save(e.copyTo(to, copy.getId()));
                }
                for (ClaimLine l : lineOf.getOrDefault(c.getId(), List.of())) {
                    lines.save(l.copyTo(to, copy.getId()));
                }
            }
        }
        logs.flush();
        lines.flush();

        // numbered claims are numbered afresh, in the order they were opened
        Map<String, String> renumbered = new HashMap<>();
        List<Claim> numbered = copyOf.keySet().stream().filter(c -> c.getNumber() != null)
                .sorted(Comparator.comparing((Claim c) -> openedOn(c, logOf.getOrDefault(c.getId(), List.of())))
                        .thenComparing(c -> copyOf.get(c).getId()))
                .toList();
        for (Claim c : numbered) {
            Claim copy = copyOf.get(c);
            String number = claimService.nextNumber(to, copy.getPeriodDate());
            copy.setNumber(number);
            renumbered.put(c.getNumber(), number);
        }
        for (Claim copy : copyOf.values()) {
            if (copy.getCorrects() != null && renumbered.containsKey(copy.getCorrects())) {
                copy.setCorrects(renumbered.get(copy.getCorrects()));
            }
            if (copy.getSplitFrom() != null && renumbered.containsKey(copy.getSplitFrom())) {
                copy.setSplitFrom(renumbered.get(copy.getSplitFrom()));
            }
        }
        claims.saveAllAndFlush(copyOf.values());
        // a cloned claim was added when its original was (so forward-only rates treat it alike)
        for (Map.Entry<Claim, Claim> e : copyOf.entrySet()) {
            claims.setAddedSeq(e.getValue().getId(), e.getKey().getAddedSeq());
        }

        audit.change("SHEET_CLONE_MADE", sheetId, by, "to", to);
        audit.change("SHEET_CLONED", to, by, "from", sheetId);
        RollupService.Snapshot figures = rollup.snapshot(to);
        for (RollupService.Figures f : figures.people().values()) {
            audit.change("ROLLUP", to, by, "person", f.name(), "claimed", f.claimed(), "due-total", f.dueTotal(),
                    "overdue-total", f.overdueTotal());
        }
        audit.change("TOTALS", to, by, "claimed-total", figures.claimedTotal(), "due-total", figures.dueTotal(),
                "overdue-total", figures.overdueTotal());
        rollup.alerts(to, by, null, figures);
    }

    /** The sheet's today when a claim was opened: its first OPEN log line, else its date. */
    private static LocalDate openedOn(Claim c, List<ClaimLogEntry> log) {
        return log.stream().filter(e -> e.getStatus() == ClaimStatus.OPEN).map(ClaimLogEntry::getOn).findFirst()
                .orElse(c.getDate());
    }
}
