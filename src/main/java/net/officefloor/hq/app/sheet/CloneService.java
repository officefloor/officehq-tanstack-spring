package net.officefloor.hq.app.sheet;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimComment;
import net.officefloor.hq.app.claim.ClaimCommentRepository;
import net.officefloor.hq.app.claim.ClaimLine;
import net.officefloor.hq.app.claim.ClaimLineRepository;
import net.officefloor.hq.app.claim.ClaimLogEntry;
import net.officefloor.hq.app.claim.ClaimLogRepository;
import net.officefloor.hq.app.claim.ClaimRepository;
import net.officefloor.hq.app.claim.ClaimService;
import net.officefloor.hq.app.claim.ClaimStatus;
import net.officefloor.hq.app.holiday.Holiday;
import net.officefloor.hq.app.holiday.HolidayRepository;
import net.officefloor.hq.app.patron.Patronage;
import net.officefloor.hq.app.patron.PatronageRepository;
import net.officefloor.hq.app.period.Period;
import net.officefloor.hq.app.period.PeriodRepository;
import net.officefloor.hq.app.person.Person;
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
import net.officefloor.hq.app.settings.Role;
import net.officefloor.hq.app.settings.SettingsService;
import net.officefloor.hq.app.settings.SheetRole;
import net.officefloor.hq.app.settings.SheetRoleRepository;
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
 * Cloning a sheet to a new id. The clone gets the sheet's today, settings, roles, rates, holidays,
 * void reasons, templates, people (grades, terms, contacts, aliases, holds, retirements, patrons),
 * pools, periods (all open) and claims (status, frozen figures, dates, notes, tags, logs and
 * comments). Each claim that had a number takes the clone's next, in the order the claims were opened
 * (by the sheet's today when each was opened, then by the order they were added to the clone: person
 * by person in list order); statements are not copied, so no figure a statement bound goes with them.
 */
@Service
public class CloneService {

    private static final Pattern SHEET_ID = Pattern.compile("[A-Za-z0-9._-]{1,100}");

    private final SheetService sheets;
    private final SheetRepository sheetRows;
    private final SettingsService settings;
    private final SheetRoleRepository roles;
    private final RateRepository rates;
    private final RateVersionRepository rateVersions;
    private final HolidayRepository holidays;
    private final VoidReasonRepository voidReasons;
    private final ClaimTemplateRepository templates;
    private final PersonRepository people;
    private final PatronageRepository patronages;
    private final PoolRepository pools;
    private final PoolMemberRepository members;
    private final PeriodRepository periods;
    private final ClaimRepository claims;
    private final ClaimLogRepository logs;
    private final ClaimCommentRepository comments;
    private final ClaimLineRepository lines;
    private final net.officefloor.hq.app.claim.ClaimShareRepository shares;
    private final ClaimService claimService;
    private final RollupService rollup;
    private final Audit audit;

    public CloneService(SheetService sheets, SheetRepository sheetRows, SettingsService settings,
            SheetRoleRepository roles, RateRepository rates, HolidayRepository holidays,
            VoidReasonRepository voidReasons, ClaimTemplateRepository templates, PersonRepository people,
            PatronageRepository patronages, PoolRepository pools, PoolMemberRepository members,
            PeriodRepository periods, ClaimRepository claims, ClaimLogRepository logs,
            ClaimCommentRepository comments, ClaimLineRepository lines, ClaimService claimService, RollupService rollup, Audit audit,
            RateVersionRepository rateVersions, net.officefloor.hq.app.claim.ClaimShareRepository shares) {
        this.shares = shares;
        this.rateVersions = rateVersions;
        this.sheets = sheets;
        this.sheetRows = sheetRows;
        this.settings = settings;
        this.roles = roles;
        this.rates = rates;
        this.holidays = holidays;
        this.voidReasons = voidReasons;
        this.templates = templates;
        this.people = people;
        this.patronages = patronages;
        this.pools = pools;
        this.members = members;
        this.periods = periods;
        this.claims = claims;
        this.logs = logs;
        this.comments = comments;
        this.lines = lines;
        this.claimService = claimService;
        this.rollup = rollup;
        this.audit = audit;
    }

    /**
     * A steward clones the sheet to {@code toSheet}, auditing SHEET_CLONE_MADE on this sheet, then
     * SHEET_CLONED on the clone followed by its rollup line for every person and its totals. Refused
     * (403) for anyone but a steward; (422) for a blank or malformed id; (409) when the other sheet
     * has ever been used (it must be empty).
     */
    @Transactional
    public String cloneSheet(String sheetId, String user, String toSheet) {
        String target = toSheet == null ? "" : toSheet.trim();
        if (!SHEET_ID.matcher(target).matches()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Give the id of the sheet to clone to");
        }
        Sheet source = sheets.load(sheetId, user);
        if (settings.roleOf(sheetId, user) != Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only a steward can clone the sheet");
        }
        if (target.equals(sheetId) || sheetRows.existsById(target)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The other sheet is not empty");
        }
        sheetRows.lockById(sheetId);

        try {
            sheetRows.saveAndFlush(source.cloneAs(target, user, Instant.now()));
        } catch (DataIntegrityViolationException raced) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The other sheet is not empty");
        }

        for (SheetRole r : roles.findBySheetIdOrderByUserNameAsc(sheetId)) {
            roles.save(new SheetRole(target, r.getUserName(), r.getRole()));
        }
        for (Rate r : rates.findBySheetIdOrderByGradeAscFromAscIdAsc(sheetId)) {
            rates.save(r.copyFor(target));
        }
        for (RateVersion v : rateVersions.findBySheetIdOrderByGradeAscFromAscVersionAsc(sheetId)) {
            rateVersions.save(v.copyFor(target));
        }
        for (Holiday h : holidays.findBySheetIdOrderByDayAsc(sheetId)) {
            holidays.save(new Holiday(target, h.getDay()));
        }
        for (VoidReason v : voidReasons.findBySheetIdOrderByIdAsc(sheetId)) {
            voidReasons.save(new VoidReason(target, v.getReason()));
        }
        for (ClaimTemplate t : templates.findBySheetIdOrderByNameAsc(sheetId)) {
            templates.save(new ClaimTemplate(target, t.getName(), t.getAmount(), t.getNote()));
        }
        // Every period, open.
        for (Period p : periods.findBySheetIdOrderByFromAscIdAsc(sheetId)) {
            periods.save(new Period(target, p.getName(), p.getFrom(), p.getTo(), p.getCap()));
        }
        roles.flush();
        rates.flush();
        rateVersions.flush();
        holidays.flush();
        voidReasons.flush();
        templates.flush();
        periods.flush();

        // The people, in list order, and their patrons.
        List<Person> theirs = people.findBySheetIdOrderByListPositionAscIdAsc(sheetId);
        Map<Long, Long> personIds = new HashMap<>();
        for (Person p : theirs) {
            personIds.put(p.getId(), people.save(p.cloneTo(target)).getId());
        }
        people.flush();
        for (Patronage k : patronages.findBySheetIdOrderByIdAsc(sheetId)) {
            Long person = personIds.get(k.getPersonId());
            Long patron = personIds.get(k.getPatronId());
            if (person != null && patron != null) {
                patronages.save(new Patronage(target, person, patron));
            }
        }
        patronages.flush();

        // The pools and their members (people or pools).
        List<Pool> sourcePools = pools.findBySheetIdOrderByIdAsc(sheetId);
        Map<Long, Long> poolIds = new HashMap<>();
        for (Pool p : sourcePools) {
            poolIds.put(p.getId(), pools.save(new Pool(target, p.getName())).getId());
        }
        pools.flush();
        if (!sourcePools.isEmpty()) {
            for (PoolMember m : members.findByPoolIdInOrderByIdAsc(poolIds.keySet())) {
                Long pool = poolIds.get(m.getPoolId());
                PoolMember copy;
                if (m.getMemberPoolId() != null) {
                    copy = PoolMember.ofPool(target, pool, poolIds.get(m.getMemberPoolId()), m.getShare());
                } else {
                    Long person = personIds.get(m.getPersonId());
                    if (person == null) {
                        continue;
                    }
                    copy = new PoolMember(target, pool, person, m.getShare());
                }
                members.save(copy.during(m.getFromDate(), m.getToDate()));
            }
            members.flush();
        }

        // The claims, person by person, each person's in the order they are listed (oldest first).
        List<Claim> sourceClaims = new ArrayList<>();
        Map<Long, Claim> copies = new HashMap<>();
        Map<Long, List<ClaimLogEntry>> logsOf = new HashMap<>();
        for (Person p : theirs) {
            List<Claim> own = new ArrayList<>(claims.lockBySheetIdAndPersonId(sheetId, p.getId()));
            own.sort(Comparator.comparing(Claim::getListOrder, Comparator.nullsFirst(Comparator.naturalOrder()))
                    .thenComparing(Claim::getId));
            for (Claim c : own) {
                Claim copy = claims.save(c.transferredTo(target, personIds.get(p.getId()), claims.nextListOrder()));
                sourceClaims.add(c);
                copies.put(c.getId(), copy);
                logsOf.put(c.getId(), logs.findBySheetIdAndClaimIdOrderByIdAsc(sheetId, c.getId()));
            }
        }
        claims.flush();

        // Each claim that had a number takes the clone's next, in the order they were opened.
        Map<String, String> renumbered = new HashMap<>();
        List<Claim> numbered = sourceClaims.stream()
                .filter(c -> c.getNumber() != null)
                .sorted(Comparator.comparing((Claim c) -> openedOn(logsOf.get(c.getId())),
                        Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(c -> copies.get(c.getId()).getId()))
                .toList();
        for (Claim c : numbered) {
            Claim copy = copies.get(c.getId());
            claimService.number(target, user, copy);
            renumbered.put(c.getNumber(), copy.getNumber());
        }
        for (Claim c : sourceClaims) {
            Claim copy = copies.get(c.getId());
            copy.renameLinks(c.getCorrects() == null ? null : renumbered.getOrDefault(c.getCorrects(), c.getCorrects()),
                    c.getSplitFrom() == null ? null : renumbered.getOrDefault(c.getSplitFrom(), c.getSplitFrom()));
            claims.save(copy);
        }
        claims.flush();

        // Their logs and comments.
        for (Claim c : sourceClaims) {
            Long copyId = copies.get(c.getId()).getId();
            for (ClaimLogEntry e : logsOf.get(c.getId())) {
                logs.save(new ClaimLogEntry(target, copyId, e.getStatus(), e.getChangedBy(), e.getChangedOn(), e.getDue()));
            }
            for (ClaimComment k : comments.findBySheetIdAndClaimIdOrderByIdAsc(sheetId, c.getId())) {
                comments.save(new ClaimComment(target, copyId, k.getText(), k.getWrittenBy(), k.getWrittenOn()));
            }
            for (ClaimLine l : lines.findBySheetIdAndClaimIdOrderByIdAsc(sheetId, c.getId())) {
                lines.save(new ClaimLine(target, copyId, l.getLabel(), l.getQty(), l.getUnit()));
            }
            for (net.officefloor.hq.app.claim.ClaimShare k : shares.findBySheetIdAndClaimIdOrderByIdAsc(sheetId, c.getId())) {
                Long holder = personIds.get(k.getPersonId());
                if (holder != null) {
                    shares.save(new net.officefloor.hq.app.claim.ClaimShare(target, copyId, holder, k.getShare()));
                }
            }
        }
        logs.flush();
        comments.flush();
        lines.flush();
        shares.flush();

        audit.change("SHEET_CLONE_MADE", sheetId, user, "to=" + target);
        audit.change("SHEET_CLONED", target, user, "from=" + sheetId);
        RollupService.Snapshot now = rollup.snapshot(target);
        now.people().values().forEach(f -> audit.change("ROLLUP", target, user, "person=" + f.name(),
                "claimed=" + f.claimed(), "due-total=" + f.dueTotal(), "overdue-total=" + f.overdueTotal()));
        audit.change("TOTALS", target, user, "claimed-total=" + now.claimedTotal(), "due-total=" + now.dueTotal(),
                "overdue-total=" + now.overdueTotal());
        return target;
    }

    /** The sheet's today when the claim was (first) opened, from its log; null when the log does not say. */
    private static LocalDate openedOn(List<ClaimLogEntry> log) {
        return log.stream()
                .filter(e -> e.getStatus() == ClaimStatus.OPEN)
                .map(ClaimLogEntry::getChangedOn)
                .filter(Objects::nonNull)
                .findFirst()
                .orElse(null);
    }
}
