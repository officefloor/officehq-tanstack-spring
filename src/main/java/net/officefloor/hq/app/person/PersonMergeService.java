package net.officefloor.hq.app.person;

import java.util.Comparator;
import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.access.AccessService;
import net.officefloor.hq.app.access.ActionRefusedException;
import net.officefloor.hq.app.access.Role;
import net.officefloor.hq.app.access.ViewerGuard;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimRepository;
import net.officefloor.hq.app.crew.Crew;
import net.officefloor.hq.app.crew.CrewMember;
import net.officefloor.hq.app.crew.CrewMemberRepository;
import net.officefloor.hq.app.crew.CrewRepository;
import net.officefloor.hq.app.pool.PoolMember;
import net.officefloor.hq.app.pool.PoolMemberRepository;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.statement.StatementRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * A steward's merge of one person into another on the same sheet. The merged person's claims move to
 * the other (numbers, dates and statuses kept, listed after the other's own claims in the order they
 * were added, each keeping any figure a statement bound it to); their name and aliases become the other's aliases;
 * their patrons are added to the other's (never the other themselves, never twice), anyone naming them
 * as patron names the other instead (never twice, never themselves), and their pool places move to the
 * other (shares added where the other is already a member), as do their crew places (lead or member;
 * dropped where the other is already in that crew). Their statements count among the other's
 * (the other's last statement stays theirs, or, having none, becomes the merged person's last); their
 * holds, watchers and contact go with them, and they leave the sheet.
 */
@Service
public class PersonMergeService {

    private final PersonRepository people;
    private final PersonPatronRepository patrons;
    private final PersonWatchRepository watches;
    private final PersonSnapshotRepository snapshots;
    private final ClaimRepository claims;
    private final StatementRepository statements;
    private final PoolMemberRepository poolMembers;
    private final AccessService access;
    private final ViewerGuard viewers;
    private final RollupService rollup;
    private final Audit audit;
    private final net.officefloor.hq.app.plan.PlanRepository plans;
    private final CrewRepository crews;
    private final CrewMemberRepository crewMembers;
    private final net.officefloor.hq.app.period.PeriodRepository periods;

    public PersonMergeService(PersonRepository people, PersonPatronRepository patrons, PersonWatchRepository watches, PersonSnapshotRepository snapshots,
            ClaimRepository claims, StatementRepository statements, PoolMemberRepository poolMembers,
            AccessService access, ViewerGuard viewers, RollupService rollup, Audit audit,
            net.officefloor.hq.app.plan.PlanRepository plans, CrewRepository crews,
            CrewMemberRepository crewMembers, net.officefloor.hq.app.period.PeriodRepository periods) {
        this.periods = periods;
        this.plans = plans;
        this.crews = crews;
        this.crewMembers = crewMembers;
        this.people = people;
        this.patrons = patrons;
        this.watches = watches;
        this.snapshots = snapshots;
        this.claims = claims;
        this.statements = statements;
        this.poolMembers = poolMembers;
        this.access = access;
        this.viewers = viewers;
        this.rollup = rollup;
        this.audit = audit;
    }

    /** Merge person `id` into person `intoId`; returns the person merged into. Refused (writing nothing)
     *  for anyone but a steward, a merge of a person into themselves, or either of them retired. */
    @Transactional
    public Person merge(String sheetId, String user, Long id, Long intoId) {
        viewers.requireEditor(sheetId, user);
        String by = user.trim();
        if (access.roleOf(sheetId, by) != Role.steward) {
            throw new ActionRefusedException("Only a steward may merge people");
        }
        Person from = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, id));
        Person into = people.findByIdAndSheetId(intoId, sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, intoId));
        if (from.getId().equals(into.getId())) {
            throw new InvalidMergeException(from.getName() + " cannot be merged into themselves");
        }
        if (from.isRetired() || into.isRetired()) {
            throw new InvalidMergeException("A retired person cannot be merged");
        }
        RollupService.Snapshot before = rollup.capture(sheetId);

        // claims: listed after the other's own (as newer), in the order they were added
        List<Claim> moving = claims.findBySheetIdAndPersonIdOrderByIdDesc(sheetId, from.getId()).stream()
                .sorted(Comparator.comparing(Claim::getId)).toList();
        for (Claim c : moving) {
            c.mergeInto(into.getId(), claims.nextListOrder());
        }
        claims.flush();

        // patrons the merged person named become the other's
        for (PersonPatron link : patrons.findByPersonIdOrderByIdAsc(from.getId())) {
            Long patron = link.getPatronId();
            if (!patron.equals(into.getId()) && !patrons.existsByPersonIdAndPatronId(into.getId(), patron)) {
                patrons.saveAndFlush(new PersonPatron(sheetId, into.getId(), patron));
            }
            patrons.delete(link);
            patrons.flush();
        }
        // anyone naming the merged person as patron names the other instead
        for (PersonPatron link : patrons.findByPatronIdOrderByIdAsc(from.getId())) {
            Long person = link.getPersonId();
            if (!person.equals(into.getId()) && !patrons.existsByPersonIdAndPatronId(person, into.getId())) {
                patrons.saveAndFlush(new PersonPatron(sheetId, person, into.getId()));
            }
            patrons.delete(link);
            patrons.flush();
        }

        // pool places move to the other, shares added where the other is already a member
        for (PoolMember member : poolMembers.findByPersonIdOrderByIdAsc(from.getId())) {
            var existing = poolMembers.findByPoolIdAndPersonId(member.getPoolId(), into.getId());
            if (existing.isPresent()) {
                existing.get().addShare(member.getShare());
                poolMembers.delete(member);
            } else {
                member.moveTo(into.getId());
            }
            poolMembers.flush();
        }

        // crew places move to the other: a lead place makes them the lead (dropping their own member
        // place there), a member place is dropped where the other is already in the crew
        List<CrewMember> crewPlaces = crewMembers.findBySheetIdOrderByIdAsc(sheetId);
        for (Crew crew : crews.findBySheetIdOrderByIdAsc(sheetId)) {
            if (from.getId().equals(crew.getLeadId())) {
                crew.moveLeadTo(into.getId());
                for (CrewMember m : crewPlaces) {
                    if (m.getCrewId().equals(crew.getId()) && into.getId().equals(m.getPersonId())) {
                        crewMembers.delete(m);
                    }
                }
            }
        }
        crews.flush();
        crewMembers.flush();
        for (CrewMember m : crewMembers.findBySheetIdOrderByIdAsc(sheetId)) {
            if (!from.getId().equals(m.getPersonId())) {
                continue;
            }
            Crew crew = crews.findById(m.getCrewId()).orElse(null);
            if ((crew != null && into.getId().equals(crew.getLeadId()))
                    || crewMembers.existsByCrewIdAndPersonId(m.getCrewId(), into.getId())) {
                crewMembers.delete(m);
            } else {
                m.moveTo(into.getId());
            }
            crewMembers.flush();
        }

        // plans move to the other, with the claims they made
        for (net.officefloor.hq.app.plan.Plan plan : plans.findByPersonId(from.getId())) {
            plan.moveTo(into.getId());
        }
        plans.flush();

        // the fixed figures of closed and soft-closed periods count as the other's
        for (net.officefloor.hq.app.period.Period period : periods.findBySheetIdOrderByFromAsc(sheetId)) {
            period.mergePerson(from.getId(), into.getId());
        }
        periods.flush();

        // statements count among the other's, before their own; watchers (and holds and contact, with
        // the person) are dropped
        statements.carry(from.getId(), sheetId, into.getId());
        watches.deleteAll(watches.findByPersonId(from.getId()));
        watches.flush();
        // their snapshot lines go with them
        snapshots.deleteAll(snapshots.findByPersonIdOrderByIdAsc(from.getId()));
        snapshots.flush();

        String fromName = from.getName();
        List<String> aliases = new java.util.ArrayList<>();
        aliases.add(fromName);
        aliases.addAll(from.getAliasesAsAdded());
        people.delete(from);
        people.flush();
        for (String alias : aliases) {
            into.addAlias(alias);
        }
        people.flush();

        audit.change("PERSON_MERGED", sheetId, user, "from=" + fromName, "into=" + into.getName());
        rollup.record(sheetId, user, before);
        return into;
    }
}
