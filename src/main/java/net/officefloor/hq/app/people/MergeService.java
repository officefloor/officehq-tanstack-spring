package net.officefloor.hq.app.people;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.access.AccessService;
import net.officefloor.hq.app.claims.Claim;
import net.officefloor.hq.app.claims.ClaimRepository;
import net.officefloor.hq.app.claims.Rollup;
import net.officefloor.hq.app.plans.Plan;
import net.officefloor.hq.app.plans.PlanRepository;
import net.officefloor.hq.app.periods.PeriodPersonTotal;
import net.officefloor.hq.app.periods.OpeningBalance;
import net.officefloor.hq.app.periods.PeriodPersonTotalRepository;
import net.officefloor.hq.app.crews.CrewService;
import net.officefloor.hq.app.pools.PoolMember;
import net.officefloor.hq.app.pools.PoolMemberRepository;
import net.officefloor.hq.app.statements.StatementService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * A steward merges a person into another on the same sheet. The merged person's claims move to the
 * other (numbers and dates kept, listed after the other's claims in the order they were added, each
 * keeping any figure a statement bound it to); their name and aliases become the other's aliases;
 * their patrons are added to the other's (not themselves, no repeats) and anyone naming them as a
 * patron names the other instead (no repeats); their pool memberships move to the other (shares
 * added when the other is already a member), as do their fixed period totals. Their statements join
 * the other's (the count is the two added; the other's last statement stays the last, or, having
 * none, theirs becomes it). Their holds, watchers and contact are dropped, and they leave the sheet. Not a steward: 403; the same
 * person: 409; either retired: 422.
 */
@Service
public class MergeService {

    private final PersonRepository people;
    private final PersonAliasRepository aliases;
    private final PersonPatronRepository patrons;
    private final PersonWatchRepository watches;
    private final ClaimRepository claims;
    private final StatementService statementService;
    private final PoolMemberRepository poolMembers;
    private final PeriodPersonTotalRepository periodTotals;
    private final net.officefloor.hq.app.periods.OpeningBalanceRepository openings;
    private final AccessService access;
    private final Rollup rollup;
    private final Audit audit;
    private final PlanRepository plans;
    private final CrewService crews;

    public MergeService(PersonRepository people, PersonAliasRepository aliases, PersonPatronRepository patrons,
            PersonWatchRepository watches, ClaimRepository claims, StatementService statementService,
            PoolMemberRepository poolMembers, PeriodPersonTotalRepository periodTotals,
            net.officefloor.hq.app.periods.OpeningBalanceRepository openings, AccessService access,
            Rollup rollup, Audit audit, PlanRepository plans, CrewService crews) {
        this.crews = crews;
        this.people = people;
        this.aliases = aliases;
        this.patrons = patrons;
        this.watches = watches;
        this.claims = claims;
        this.statementService = statementService;
        this.poolMembers = poolMembers;
        this.periodTotals = periodTotals;
        this.openings = openings;
        this.access = access;
        this.rollup = rollup;
        this.audit = audit;
        this.plans = plans;
    }

    /** Merges the person into the other; returns the other as it stands after. */
    @Transactional
    public Person merge(String sheetId, String user, long personId, long intoId) {
        access.refuseUnlessSteward(sheetId, user, "merge people");
        Person from = people.lockByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        Person into = people.lockByIdAndSheetId(intoId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        if (from.getId().equals(into.getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a person cannot be merged into themselves");
        }
        if (from.isRetired() || into.isRetired()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "a retired person cannot be merged");
        }
        Rollup.Snapshot before = rollup.snapshot(sheetId);
        Long fromId = from.getId();
        Long toId = into.getId();

        // claims: listed after the other's, in the order they were added, keeping their bound figures
        long listed = claims.lastListed(sheetId);
        for (Claim claim : claims.findBySheetIdAndPersonIdOrderByIdAsc(sheetId, fromId)) {
            claim.mergeInto(toId);
            claim.setListed(++listed);
            claims.save(claim);
        }
        claims.flush();

        // plans follow the claims to the other
        for (Plan plan : plans.findBySheetIdOrderByIdAsc(sheetId)) {
            if (fromId.equals(plan.getPersonId())) {
                plan.mergeInto(toId);
                plans.save(plan);
            }
        }
        plans.flush();

        // statements join the other's; watchers are dropped
        statementService.carryOver(sheetId, fromId, sheetId, toId);
        watches.deleteAll(watches.findByPersonIdOrderByIdAsc(fromId));
        watches.flush();

        // patrons: theirs added to the other's; anyone naming them names the other instead
        List<PersonPatron> links = patrons.findBySheetId(sheetId);
        Set<String> kept = new HashSet<>();
        List<long[]> wanted = new ArrayList<>();
        List<PersonPatron> drop = new ArrayList<>();
        for (PersonPatron link : links) {
            if (fromId.equals(link.getPersonId()) || fromId.equals(link.getPatronId())) {
                drop.add(link);
            } else {
                kept.add(link.getPersonId() + ":" + link.getPatronId());
            }
        }
        for (PersonPatron link : drop) {
            long person = fromId.equals(link.getPersonId()) ? toId : link.getPersonId();
            long patron = fromId.equals(link.getPatronId()) ? toId : link.getPatronId();
            if (person != patron && kept.add(person + ":" + patron)) {
                wanted.add(new long[] {person, patron});
            }
        }
        patrons.deleteAll(drop);
        patrons.flush();
        for (long[] w : wanted) {
            patrons.save(new PersonPatron(sheetId, w[0], w[1]));
        }
        patrons.flush();

        // pool memberships move, shares added where the other is already a member
        List<PoolMember> members = poolMembers.findBySheetIdOrderByIdAsc(sheetId);
        Map<Long, PoolMember> intoMembership = new HashMap<>();
        for (PoolMember m : members) {
            if (toId.equals(m.getPersonId())) {
                intoMembership.put(m.getPoolId(), m);
            }
        }
        for (PoolMember m : members) {
            if (!fromId.equals(m.getPersonId())) {
                continue;
            }
            PoolMember theirs = intoMembership.get(m.getPoolId());
            if (theirs != null) {
                theirs.setShare(theirs.getShare().add(m.getShare()));
                poolMembers.delete(m);
            } else {
                m.setPersonId(toId);
            }
        }
        poolMembers.flush();

        // the crews they lead are led by the other; their crew memberships move to the other
        crews.mergeInto(sheetId, fromId, toId);

        // a closed period's fixed totals and carried figures follow the claims
        List<PeriodPersonTotal> fixed = periodTotals.findAll().stream()
                .filter(t -> fromId.equals(t.getPersonId())).toList();
        for (PeriodPersonTotal t : fixed) {
            BigDecimal sum = t.getTotal();
            BigDecimal carried = t.getCarried();
            List<PeriodPersonTotal> others = periodTotals.findByPeriodIdIn(List.of(t.getPeriodId())).stream()
                    .filter(o -> toId.equals(o.getPersonId())).toList();
            for (PeriodPersonTotal o : others) {
                sum = sum.add(o.getTotal());
                if (o.getCarried() != null) {
                    carried = carried == null ? o.getCarried() : carried.add(o.getCarried());
                }
            }
            periodTotals.deleteAll(others);
            periodTotals.delete(t);
            periodTotals.flush();
            periodTotals.save(new PeriodPersonTotal(t.getPeriodId(), toId, sum, carried));
        }
        periodTotals.flush();

        // their opening balances follow them into the other
        for (OpeningBalance o : openings.findByPersonId(fromId)) {
            o.setPersonId(toId);
        }
        openings.flush();

        // the name and aliases become the other's aliases; the person leaves the sheet
        List<PersonAlias> theirAliases = aliases.findByPersonId(fromId);
        String name = from.getName();
        aliases.deleteAll(theirAliases);
        aliases.flush();
        people.delete(from);
        people.flush();
        aliases.save(new PersonAlias(sheetId, toId, name));
        for (PersonAlias a : theirAliases) {
            aliases.save(new PersonAlias(sheetId, toId, a.getAlias()));
        }
        aliases.flush();

        audit.recordOnCommit("PERSON_MERGED sheet=" + sheetId + " by=" + user
                + " from=" + name + " into=" + into.getName());
        rollup.recordChanges(sheetId, user, before);
        return into;
    }
}
