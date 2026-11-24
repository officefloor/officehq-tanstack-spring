package net.officefloor.hq.app.sheet;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimComment;
import net.officefloor.hq.app.claim.ClaimLine;
import net.officefloor.hq.app.claim.ClaimLineRepository;
import net.officefloor.hq.app.claim.ClaimCommentRepository;
import net.officefloor.hq.app.claim.ClaimLogEntry;
import net.officefloor.hq.app.claim.ClaimLogRepository;
import net.officefloor.hq.app.claim.ClaimRepository;
import net.officefloor.hq.app.claim.ClaimService;
import net.officefloor.hq.app.claim.ClaimStatus;
import net.officefloor.hq.app.claim.SheetTagService;
import net.officefloor.hq.app.holiday.Holiday;
import net.officefloor.hq.app.holiday.HolidayRepository;
import net.officefloor.hq.app.patron.Patron;
import net.officefloor.hq.app.patron.PatronRepository;
import net.officefloor.hq.app.period.Period;
import net.officefloor.hq.app.period.PeriodRepository;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonGrade;
import net.officefloor.hq.app.person.PersonHold;
import net.officefloor.hq.app.person.PersonPastRetirement;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.pool.Pool;
import net.officefloor.hq.app.pool.PoolMember;
import net.officefloor.hq.app.pool.PoolMemberRepository;
import net.officefloor.hq.app.pool.PoolRepository;
import net.officefloor.hq.app.rate.Rate;
import net.officefloor.hq.app.rate.RateRepository;
import net.officefloor.hq.app.rate.RateVersion;
import net.officefloor.hq.app.rate.RateVersionRepository;
import net.officefloor.hq.app.role.Delegation;
import net.officefloor.hq.app.role.DelegationRepository;
import net.officefloor.hq.app.role.Permission;
import net.officefloor.hq.app.role.Role;
import net.officefloor.hq.app.role.RoleService;
import net.officefloor.hq.app.role.SheetPermission;
import net.officefloor.hq.app.role.SheetPermissionRepository;
import net.officefloor.hq.app.role.SheetRole;
import net.officefloor.hq.app.role.SheetRoleRepository;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.template.ClaimTemplate;
import net.officefloor.hq.app.template.ClaimTemplateRepository;
import net.officefloor.hq.app.voidreason.VoidReason;
import net.officefloor.hq.app.voidreason.VoidReasonRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * A steward clones the sheet to another id, which must never have been used. The clone gets this
 * sheet's today, settings, roles (and permissions and delegations), rates, holidays, void reasons,
 * templates, people (grades, terms, contacts, aliases, holds, retirements, patrons), pools, periods
 * (all open) and claims (status, frozen figures, dates, notes, tags, references, logs and comments).
 * Each claim that had a number is numbered afresh by the clone's own numbering, in the order the
 * originals were opened (by the sheet's today when each was opened, then by the order they were
 * added: people in list order, each person's claims oldest first); numbers a claim names (what it
 * corrects, what it was split from) follow. Statements are not copied, so no claim stays bound to a
 * statement's figure. Audited as SHEET_CLONE_MADE on this sheet and SHEET_CLONED on the clone, the
 * clone's line followed by its rollup lines for every person and its totals.
 */
@Service
public class SheetCloneService {

    private final SheetRepository sheets;
    private final RoleService roleService;
    private final SheetRoleRepository roles;
    private final SheetPermissionRepository permissions;
    private final DelegationRepository delegations;
    private final RateRepository rates;
    private final RateVersionRepository rateVersions;
    private final HolidayRepository holidays;
    private final VoidReasonRepository voidReasons;
    private final ClaimTemplateRepository templates;
    private final PersonRepository people;
    private final PatronRepository patrons;
    private final PoolRepository pools;
    private final PoolMemberRepository poolMembers;
    private final PeriodRepository periods;
    private final ClaimRepository claims;
    private final ClaimLogRepository log;
    private final ClaimCommentRepository comments;
    private final ClaimLineRepository claimLines;
    private final ClaimService claimService;
    private final SheetTagService sheetTags;
    private final RollupService rollup;
    private final Audit audit;
    private final Clock clock = Clock.systemDefaultZone();

    public SheetCloneService(SheetRepository sheets, RoleService roleService,
            SheetRoleRepository roles, SheetPermissionRepository permissions, DelegationRepository delegations,
            RateRepository rates, HolidayRepository holidays, VoidReasonRepository voidReasons,
            ClaimTemplateRepository templates, PersonRepository people, PatronRepository patrons,
            PoolRepository pools, PoolMemberRepository poolMembers, PeriodRepository periods,
            ClaimRepository claims, ClaimLogRepository log, ClaimCommentRepository comments,
            ClaimService claimService, SheetTagService sheetTags, RollupService rollup, Audit audit,
            ClaimLineRepository claimLines, RateVersionRepository rateVersions) {
        this.rateVersions = rateVersions;
        this.claimLines = claimLines;
        this.sheets = sheets;
        this.roleService = roleService;
        this.roles = roles;
        this.permissions = permissions;
        this.delegations = delegations;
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
        this.log = log;
        this.comments = comments;
        this.claimService = claimService;
        this.sheetTags = sheetTags;
        this.rollup = rollup;
        this.audit = audit;
    }

    /** Clone the sheet {@code sheetId} to the never-used id {@code toSheet}; returns the clone. */
    @Transactional
    public Sheet cloneSheet(String sheetId, String user, String toSheet) {
        String target = toSheet == null ? "" : toSheet.trim();
        if (target.isEmpty() || target.length() > 200) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Enter the sheet to clone to");
        }
        Sheet source = sheets.findById(sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such sheet"));
        if (roleService.roleOf(sheetId, user) != Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only a steward can clone the sheet");
        }
        if (sheets.existsById(target)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "That sheet is already in use");
        }

        // The sheet itself, with its today and settings.
        try {
            sheets.saveAndFlush(source.cloneAs(target, user, Instant.now(clock)));
        } catch (DataIntegrityViolationException raced) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "That sheet is already in use");
        }

        // Roles, permissions and delegations.
        for (SheetRole r : roles.findBySheetIdOrderByUserNameAsc(sheetId)) {
            roles.save(new SheetRole(target, r.getUserName(), r.getRole()));
        }
        for (SheetPermission p : permissions.findBySheetId(sheetId)) {
            Permission.parse(p.getAction())
                    .ifPresent(action -> permissions.save(new SheetPermission(target, action, p.getRoles())));
        }
        for (Delegation d : delegations.findBySheetIdOrderByIdAsc(sheetId)) {
            delegations.save(new Delegation(target, d.getUserName(), d.getSteward(), d.getFrom(), d.getTo()));
        }

        // Rates, holidays, void reasons, templates and the tags used.
        for (Rate r : rates.findBySheetIdOrderByGradeAscFromDateAsc(sheetId)) {
            Rate copy = new Rate(target, r.getGrade(), r.getFromDate(), r.getToDate(), r.getRate());
            copy.setVersion(r.getVersion());
            copy.setForwardAfter(r.getForwardAfter());
            Rate saved = rates.save(copy);
            for (RateVersion v : rateVersions.findByRateIdOrderByVersionAsc(r.getId())) {
                rateVersions.save(new RateVersion(saved.getId(), v.getVersion(), v.getRate(), v.getToDate(),
                        v.getForwardAfter()));
            }
        }
        for (Holiday h : holidays.findBySheetIdOrderByDateAsc(sheetId)) {
            holidays.save(new Holiday(target, h.getDate()));
        }
        for (VoidReason v : voidReasons.findBySheetIdOrderByIdAsc(sheetId)) {
            voidReasons.save(new VoidReason(target, v.getReason()));
        }
        for (ClaimTemplate t : templates.findBySheetIdOrderByNameAsc(sheetId)) {
            templates.save(new ClaimTemplate(target, t.getName(), t.getAmount(), t.getNote()));
        }
        for (String tag : sheetTags.list(sheetId)) {
            sheetTags.record(target, tag);
        }

        // People, in list order, then the patron links between them.
        List<Person> originals = people.findBySheetIdOrderByPositionAscIdAsc(sheetId);
        Map<Long, Long> personIds = new HashMap<>();
        for (Person p : originals) {
            List<PersonGrade> grades = p.gradeHistory();
            Person copy = new Person(target, p.getName(), grades.get(0).getGrade());
            grades.stream().skip(1).forEach(g -> copy.setGradeFrom(g.getFromDate(), g.getGrade()));
            copy.setTerms(p.getTerms());
            p.datedTerms().forEach(t -> copy.setTermsFrom(t.getFromDate(), t.getTerms()));
            copy.setContact(p.getContact());
            copy.setTags(p.getTags());
            p.getAliases().forEach(copy::addAlias);
            p.getHolds().forEach(h -> copy.addHold(new PersonHold(h.getFromDate(), h.getToDate())));
            p.getPastRetirements().forEach(r -> copy.addPastRetirement(
                    new PersonPastRetirement(r.getFromDate(), r.getToDate())));
            copy.setRetiredFrom(p.getRetiredFrom());
            copy.setOriginSheet(p.getOriginSheet());
            copy.setPosition(p.getPosition());
            personIds.put(p.getId(), people.saveAndFlush(copy).getId());
        }
        for (Patron link : patrons.findBySheetIdOrderByIdAsc(sheetId)) {
            Long person = personIds.get(link.getPersonId());
            Long patron = personIds.get(link.getPatronId());
            if (person != null && patron != null) {
                patrons.save(new Patron(target, person, patron));
            }
        }

        // Pools, then their members (people or other pools).
        List<Pool> sourcePools = pools.findBySheetIdOrderByNameAsc(sheetId);
        Map<Long, Long> poolIds = new HashMap<>();
        for (Pool p : sourcePools) {
            poolIds.put(p.getId(), pools.saveAndFlush(new Pool(target, p.getName())).getId());
        }
        if (!poolIds.isEmpty()) {
            for (PoolMember m : poolMembers.findByPoolIdInOrderByIdAsc(poolIds.keySet())) {
                Long pool = poolIds.get(m.getPoolId());
                PoolMember copy;
                if (m.getMemberPoolId() != null) {
                    Long member = poolIds.get(m.getMemberPoolId());
                    if (member == null) {
                        continue;
                    }
                    copy = PoolMember.ofPool(pool, member, m.getShare());
                } else {
                    Long person = personIds.get(m.getPersonId());
                    if (person == null) {
                        continue;
                    }
                    copy = new PoolMember(pool, person, m.getShare());
                }
                poolMembers.save(copy.dated(m.getFromDate(), m.getToDate()));
            }
        }

        // Periods, all open.
        for (Period p : periods.findBySheetIdOrderByFromDateAsc(sheetId)) {
            Period copy = new Period(target, p.getName(), p.getFromDate(), p.getToDate());
            copy.setClaimCap(p.getClaimCap());
            periods.save(copy);
        }
        flushAll();

        // Claims: people in list order, each person's claims oldest first (the order they are added).
        Map<Long, List<Claim>> byPerson = new HashMap<>();
        for (Claim c : claims.findBySheetIdOrderByListSeqDescIdDesc(sheetId)) {
            byPerson.computeIfAbsent(c.getPersonId(), k -> new ArrayList<>()).add(c);
        }
        List<Claim> ordered = new ArrayList<>();
        for (Person p : originals) {
            List<Claim> own = new ArrayList<>(byPerson.getOrDefault(p.getId(), List.of()));
            own.sort(Comparator.comparing(Claim::getId));
            ordered.addAll(own);
        }
        Map<Long, List<ClaimLogEntry>> logs = new HashMap<>();
        for (ClaimLogEntry e : log.findBySheetIdOrderByIdAsc(sheetId)) {
            logs.computeIfAbsent(e.getClaimId(), k -> new ArrayList<>()).add(e);
        }
        Map<Long, List<ClaimComment>> notes = new HashMap<>();
        for (ClaimComment n : comments.findBySheetIdOrderByIdAsc(sheetId)) {
            notes.computeIfAbsent(n.getClaimId(), k -> new ArrayList<>()).add(n);
        }
        Map<Long, List<ClaimLine>> itemLines = new HashMap<>();
        for (ClaimLine l : claimLines.findBySheetIdOrderByIdAsc(sheetId)) {
            itemLines.computeIfAbsent(l.getClaimId(), k -> new ArrayList<>()).add(l);
        }

        // The copies keep the claims' places in the list relative to each other.
        Map<Long, Claim> copies = new LinkedHashMap<>();
        List<Claim> byListOrder = new ArrayList<>(ordered);
        byListOrder.sort(Comparator.comparing(Claim::getListSeq).thenComparing(Claim::getId));
        Map<Long, Long> listSeqs = new HashMap<>();
        for (Claim c : byListOrder) {
            listSeqs.put(c.getId(), claims.nextListSeq());
        }
        for (Claim c : ordered) {
            Claim copy = new Claim(target, personIds.get(c.getPersonId()), c.getAmount(), c.getDate(), c.getNote());
            copy.setAddedStamp(c.getAddedStamp());
            copy.setStatus(c.getStatus());
            copy.setSettledDue(c.getSettledDue());
            copy.setOpenedBy(c.getOpenedBy());
            copy.setEditedBy(c.getEditedBy());
            copy.setDueBy(c.getDueBy());
            copy.setDueBySet(c.isDueBySet());
            copy.setTerms(c.getTerms());
            copy.setDeferredUntil(c.getDeferredUntil());
            copy.setProofs(c.getProofs());
            copy.setProofPhotos(c.getProofPhotos());
            copy.setLateEntry(c.isLateEntry());
            copy.setWaived(c.isWaived());
            copy.setHeld(c.isHeld());
            copy.setRemindedOn(c.getRemindedOn());
            copy.setEscalated(c.isEscalated());
            copy.setRef(c.getRef());
            copy.setTags(c.getTags());
            copy.setVoidReason(c.getVoidReason());
            copy.setSettleBatch(c.getSettleBatch());
            copy.setListSeq(listSeqs.get(c.getId()));
            copies.put(c.getId(), copy);
        }

        // Numbers afresh, in the order the originals were opened (a stable sort keeps the order added).
        List<Claim> numbered = new ArrayList<>(ordered.stream().filter(c -> c.getNumber() != null).toList());
        numbered.sort(Comparator.comparing((Claim c) -> openedOn(logs.getOrDefault(c.getId(), List.of())),
                Comparator.nullsLast(Comparator.naturalOrder())));
        Map<String, String> renumbered = new HashMap<>();
        for (Claim c : numbered) {
            Claim copy = copies.get(c.getId());
            claimService.numberArriving(target, user, copy);
            // Saved at once, so the next number in a period series counts this one.
            claims.saveAndFlush(copy);
            renumbered.putIfAbsent(c.getPersonId() + "/" + c.getNumber(), copy.getNumber());
        }
        for (Claim c : ordered) {
            Claim copy = copies.get(c.getId());
            copy.setCorrects(c.getCorrects() == null ? null
                    : renumbered.getOrDefault(c.getPersonId() + "/" + c.getCorrects(), c.getCorrects()));
            copy.setSplitFrom(c.getSplitFrom() == null ? null
                    : renumbered.getOrDefault(c.getPersonId() + "/" + c.getSplitFrom(), c.getSplitFrom()));
        }
        claims.saveAllAndFlush(copies.values());

        for (Claim c : ordered) {
            Long copyId = copies.get(c.getId()).getId();
            for (ClaimLogEntry e : logs.getOrDefault(c.getId(), List.of())) {
                log.save(new ClaimLogEntry(target, copyId, e.getStatus(), e.getChangedBy(), e.getChangedOn(),
                        e.getDue()));
            }
            for (ClaimComment n : notes.getOrDefault(c.getId(), List.of())) {
                comments.save(new ClaimComment(target, copyId, n.getText(), n.getWrittenBy(), n.getWrittenOn()));
            }
            for (ClaimLine l : itemLines.getOrDefault(c.getId(), List.of())) {
                claimLines.save(new ClaimLine(target, copyId, l.getLabel(), l.getQty(), l.getUnit()));
            }
        }
        flushAll();

        audit.recordOnCommit("SHEET_CLONE_MADE sheet=" + sheetId + " by=" + user + " to=" + target);
        audit.recordOnCommit("SHEET_CLONED sheet=" + target + " by=" + user + " from=" + sheetId);
        rollup.recordAll(target, user);
        return sheets.findById(target).orElseThrow();
    }

    private void flushAll() {
        roles.flush();
        claims.flush();
    }

    /** The sheet's today when the claim was opened: its first logged status past DRAFT. */
    private static LocalDate openedOn(List<ClaimLogEntry> lines) {
        return lines.stream().filter(e -> e.getStatus() != ClaimStatus.DRAFT).map(ClaimLogEntry::getChangedOn)
                .findFirst().orElse(null);
    }
}
