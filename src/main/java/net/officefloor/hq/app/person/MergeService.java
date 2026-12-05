package net.officefloor.hq.app.person;

import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimRepository;
import net.officefloor.hq.app.patron.Patronage;
import net.officefloor.hq.app.patron.PatronageRepository;
import net.officefloor.hq.app.crew.Crew;
import net.officefloor.hq.app.crew.CrewMember;
import net.officefloor.hq.app.crew.CrewMemberRepository;
import net.officefloor.hq.app.crew.CrewRepository;
import net.officefloor.hq.app.pool.PoolMember;
import net.officefloor.hq.app.pool.PoolMemberRepository;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.settings.Role;
import net.officefloor.hq.app.settings.SettingsService;
import net.officefloor.hq.app.sheet.SheetRepository;
import net.officefloor.hq.app.sheet.SheetService;
import net.officefloor.hq.app.statement.StatementRepository;
import net.officefloor.hq.app.watch.WatchRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Merging one person into another on a sheet. The merged person's claims move to the other (their
 * numbers, dates and any figure a statement bound them to kept, listed after the other's claims in
 * the order they were added); their statements go to the other (counted with the other's, whose last
 * statement stays theirs, or, having none, becomes the merged person's last); their name and aliases become the other's aliases; their
 * patrons are added to the other's (not the other themselves, no repeats), anyone naming them as
 * patron names the other instead (no repeats, no one their own patron), and their pool memberships
 * move to the other (shares added where the other is already a member), as do their crews: a crew they
 * lead is led by the other (who then stops being its member), and their crew memberships move to the
 * other (dropped where the other already leads or is in that crew). Their fixed period figures and opening balances are added to the other's. Their holds,
 * watchers and contact are dropped, and the merged person leaves the sheet.
 */
@Service
public class MergeService {

    private final net.officefloor.hq.app.claim.ClaimShareRepository shares;

    private static final BigDecimal HUNDRED = new BigDecimal("100.00");

    private final PersonRepository people;
    private final ClaimRepository claims;
    private final PatronageRepository patronages;
    private final PoolMemberRepository members;
    private final StatementRepository statements;
    private final WatchRepository watches;
    private final SheetService sheets;
    private final SheetRepository sheetRows;
    private final SettingsService settings;
    private final RollupService rollup;
    private final Audit audit;
    private final CrewRepository crews;
    private final CrewMemberRepository crewMembers;
    private final net.officefloor.hq.app.period.PeriodRepository periods;

    public MergeService(PersonRepository people, ClaimRepository claims, PatronageRepository patronages,
            PoolMemberRepository members, StatementRepository statements, WatchRepository watches,
            SheetService sheets, SheetRepository sheetRows, SettingsService settings, RollupService rollup,
            Audit audit, CrewRepository crews, CrewMemberRepository crewMembers,
            net.officefloor.hq.app.claim.ClaimShareRepository shares,
            net.officefloor.hq.app.period.PeriodRepository periods) {
        this.shares = shares;
        this.periods = periods;
        this.crews = crews;
        this.crewMembers = crewMembers;
        this.people = people;
        this.claims = claims;
        this.patronages = patronages;
        this.members = members;
        this.statements = statements;
        this.watches = watches;
        this.sheets = sheets;
        this.sheetRows = sheetRows;
        this.settings = settings;
        this.rollup = rollup;
        this.audit = audit;
    }

    /**
     * A steward merges the person into another on the sheet, auditing PERSON_MERGED and how the
     * figures moved; returns the person merged into. Refused (403) for anyone but a steward; (409)
     * for the same person, either of them retired, or pool shares that would add up past 100.00;
     * (404) when either is not on the sheet.
     */
    @Transactional
    public Person merge(String sheetId, String user, long fromId, long intoId) {
        sheets.load(sheetId, user);
        sheetRows.lockById(sheetId);
        if (settings.roleOf(sheetId, user) != Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only a steward can merge people");
        }
        Person from = find(sheetId, fromId);
        Person into = find(sheetId, intoId);
        if (from.getId().equals(into.getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A person cannot be merged into themselves");
        }
        if (from.isRetired() || into.isRetired()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A retired person cannot be merged");
        }
        RollupService.Snapshot before = rollup.snapshot(sheetId);

        // Pool memberships: checked first, so a refusal changes nothing.
        List<PoolMember> memberships = members.findByPersonIdOrderByIdAsc(from.getId());
        for (PoolMember m : memberships) {
            Optional<PoolMember> theirs = members.findByPoolIdAndPersonId(m.getPoolId(), into.getId());
            if (theirs.isPresent() && theirs.get().getShare().add(m.getShare()).compareTo(HUNDRED) > 0) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "The merged shares would come to more than 100.00");
            }
        }
        for (PoolMember m : memberships) {
            Optional<PoolMember> theirs = members.findByPoolIdAndPersonId(m.getPoolId(), into.getId());
            if (theirs.isPresent()) {
                theirs.get().addShare(m.getShare());
                members.delete(m);
                members.flush();
                members.saveAndFlush(theirs.get());
            } else {
                m.moveTo(into.getId());
                members.saveAndFlush(m);
            }
        }

        // Claims: moved, numbers and dates kept, listed after the other's in the order they were added.
        List<Claim> theirClaims = claims.lockBySheetIdAndPersonId(sheetId, from.getId()).stream()
                .sorted(Comparator.comparing(Claim::getId))
                .toList();
        for (Claim c : theirClaims) {
            c.mergeInto(into.getId(), claims.nextListOrder());
            claims.save(c);
        }
        claims.flush();

        // Claim shares: the other no longer holds a share of a claim now theirs; the merged person's shares
        // go to the other, dropped where it is the other's own claim or the other already holds a share of it.
        java.util.Set<Long> movedClaims = theirClaims.stream().map(Claim::getId).collect(java.util.stream.Collectors.toSet());
        for (net.officefloor.hq.app.claim.ClaimShare s : shares.findBySheetIdAndPersonId(sheetId, into.getId())) {
            if (movedClaims.contains(s.getClaimId())) {
                shares.delete(s);
            }
        }
        shares.flush();
        java.util.Set<Long> intoHolds = new java.util.HashSet<>();
        shares.findBySheetIdAndPersonId(sheetId, into.getId()).forEach(s -> intoHolds.add(s.getClaimId()));
        for (net.officefloor.hq.app.claim.ClaimShare s : shares.findBySheetIdAndPersonId(sheetId, from.getId())) {
            boolean intoOwns = claims.findById(s.getClaimId()).map(c -> c.getPersonId().equals(into.getId())).orElse(false);
            if (intoOwns || !intoHolds.add(s.getClaimId())) {
                shares.delete(s);
            } else {
                s.moveTo(into.getId());
                shares.save(s);
            }
        }
        shares.flush();

        // Anyone naming the merged person as patron names the other instead (no repeats, not themselves).
        for (Patronage link : patronages.findByPatronIdOrderByIdAsc(from.getId())) {
            if (link.getPersonId().equals(into.getId())
                    || patronages.existsByPersonIdAndPatronId(link.getPersonId(), into.getId())) {
                patronages.delete(link);
            } else {
                link.movePatron(into.getId());
                patronages.save(link);
            }
            patronages.flush();
        }
        // The merged person's patrons are added to the other's (not themselves, no repeats).
        for (Patronage link : patronages.findByPersonIdOrderByIdAsc(from.getId())) {
            Long patron = link.getPatronId();
            patronages.delete(link);
            patronages.flush();
            if (!patron.equals(into.getId()) && !patronages.existsByPersonIdAndPatronId(into.getId(), patron)) {
                patronages.saveAndFlush(new Patronage(sheetId, into.getId(), patron));
            }
        }

        // Crews: those they lead are led by the other (no longer one of its members); their memberships
        // move to the other, dropped where the other already leads or is in the crew.
        for (Crew crew : crews.findBySheetIdAndLeadIdOrderByIdAsc(sheetId, from.getId())) {
            crewMembers.findByCrewIdAndPersonId(crew.getId(), into.getId()).ifPresent(m -> {
                crewMembers.delete(m);
                crewMembers.flush();
            });
            crew.leadBy(into.getId());
            crews.saveAndFlush(crew);
        }
        for (CrewMember m : crewMembers.findByPersonIdOrderByIdAsc(from.getId())) {
            Crew crew = crews.findById(m.getCrewId()).orElseThrow();
            if (into.getId().equals(crew.getLeadId()) || crewMembers.existsByCrewIdAndPersonId(m.getCrewId(), into.getId())) {
                crewMembers.delete(m);
            } else {
                m.moveTo(into.getId());
                crewMembers.save(m);
            }
            crewMembers.flush();
        }

        // Periods: the merged person's fixed figures and opening balances are added to the other's.
        for (net.officefloor.hq.app.period.Period period : periods.findBySheetIdOrderByFromAscIdAsc(sheetId)) {
            if (period.mergePerson(from.getId(), into.getId())) {
                periods.save(period);
            }
        }
        periods.flush();

        // Statements go to the other (theirs stay last); watchers are dropped.
        statements.carry(statements.findBySheetIdAndPersonIdOrderByIdAsc(sheetId, from.getId()), sheetId, into.getId());
        watches.deleteAll(watches.findByPersonIdOrderByIdAsc(from.getId()));
        watches.flush();

        // The merged name and aliases become the other's aliases; the merged person leaves the sheet.
        String fromName = from.getName();
        List<String> fromAliases = from.getAliases();
        people.delete(from);
        people.flush();
        into.addAlias(fromName);
        fromAliases.forEach(into::addAlias);
        Person merged = people.saveAndFlush(into);

        audit.change("PERSON_MERGED", sheetId, user, "from=" + fromName, "into=" + merged.getName());
        rollup.audit(sheetId, user, before);
        return merged;
    }

    private Person find(String sheetId, long id) {
        return people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
    }
}
