package net.officefloor.hq.app.person;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.access.AccessService;
import net.officefloor.hq.app.access.ActionRefusedException;
import net.officefloor.hq.app.access.Role;
import net.officefloor.hq.app.access.ViewerGuard;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimComment;
import net.officefloor.hq.app.claim.ClaimCommentRepository;
import net.officefloor.hq.app.claim.ClaimLine;
import net.officefloor.hq.app.claim.ClaimLineRepository;
import net.officefloor.hq.app.claim.ClaimLogEntry;
import net.officefloor.hq.app.claim.ClaimLogRepository;
import net.officefloor.hq.app.claim.ClaimRepository;
import net.officefloor.hq.app.claim.ClaimStatus;
import net.officefloor.hq.app.claim.SheetTag;
import net.officefloor.hq.app.claim.SheetTagRepository;
import net.officefloor.hq.app.pool.PoolMemberRepository;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.SheetService;
import net.officefloor.hq.app.statement.StatementRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * A steward's transfer of a person to another sheet. The person arrives there with every grade (and
 * its from-date), their terms, contact and aliases, and their claims with status, dates, notes, tags,
 * frozen figures, logs and comments; each claim that had a number takes the next number of the other
 * sheet, in the order the claims were opened (by the sheet's today when each was opened, then by the
 * order they were added). Figures a statement bound are kept and their statements go with them;
 * references are not carried. The person leaves this sheet entirely: patron links, pool places and watches dropped.
 * Where the other sheet already has a person by one of their names or aliases, they merge into them.
 */
@Service
public class PersonTransferService {

    private final PersonRepository people;
    private final PersonPatronRepository patrons;
    private final PersonWatchRepository watches;
    private final PersonSnapshotRepository snapshots;
    private final ClaimRepository claims;
    private final ClaimLogRepository logs;
    private final ClaimCommentRepository comments;
    private final ClaimLineRepository lines;
    private final SheetTagRepository sheetTags;
    private final StatementRepository statements;
    private final PoolMemberRepository poolMembers;
    private final SheetService sheets;
    private final AccessService access;
    private final ViewerGuard viewers;
    private final RollupService rollup;
    private final Audit audit;
    private final net.officefloor.hq.app.plan.PlanRepository plans;
    private final net.officefloor.hq.app.plan.PlanClaimRepository planClaims;
    private final net.officefloor.hq.app.plan.PlanPauseRepository planPauses;
    private final net.officefloor.hq.app.plan.PlanChangeRepository planChanges;

    public PersonTransferService(PersonRepository people, PersonPatronRepository patrons,
            PersonWatchRepository watches, PersonSnapshotRepository snapshots, ClaimRepository claims, ClaimLogRepository logs,
            ClaimCommentRepository comments, SheetTagRepository sheetTags, StatementRepository statements,
            PoolMemberRepository poolMembers, SheetService sheets, AccessService access, ViewerGuard viewers,
            RollupService rollup, Audit audit, net.officefloor.hq.app.plan.PlanRepository plans,
            net.officefloor.hq.app.plan.PlanClaimRepository planClaims, ClaimLineRepository lines,
            net.officefloor.hq.app.plan.PlanPauseRepository planPauses,
            net.officefloor.hq.app.plan.PlanChangeRepository planChanges) {
        this.planPauses = planPauses;
        this.planChanges = planChanges;
        this.lines = lines;
        this.plans = plans;
        this.planClaims = planClaims;
        this.people = people;
        this.patrons = patrons;
        this.watches = watches;
        this.snapshots = snapshots;
        this.claims = claims;
        this.logs = logs;
        this.comments = comments;
        this.sheetTags = sheetTags;
        this.statements = statements;
        this.poolMembers = poolMembers;
        this.sheets = sheets;
        this.access = access;
        this.viewers = viewers;
        this.rollup = rollup;
        this.audit = audit;
    }

    /** Transfer person `id` to sheet `toSheetId`; returns the person as they arrived there. Refused
     *  (writing nothing) for anyone but a steward, a retired person, this sheet's own id, or a contact
     *  already on the other sheet. Arriving where a person already has one of their names or aliases
     *  (as names are compared), they merge into that person as a merge does: their claims listed after
     *  the other's own, their name and aliases joined to the other's, figures a statement bound kept,
     *  their statements counted among the other's (whose last stays theirs, or, having none, becomes the
     *  arriving person's last); the other keeps their grade, contact and place. Refused when their names belong to more than
     *  one person there, or that person is retired. */
    @Transactional
    public Person transfer(String sheetId, String user, Long id, String toSheetId) {
        viewers.requireEditor(sheetId, user);
        String by = user.trim();
        if (access.roleOf(sheetId, by) != Role.steward) {
            throw new ActionRefusedException("Only a steward may transfer a person");
        }
        Person from = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, id));
        String to = toSheetId == null ? "" : toSheetId.trim();
        if (to.isEmpty()) {
            throw new InvalidTransferException("Give the id of the sheet to transfer to");
        }
        if (to.equals(sheetId)) {
            throw new InvalidTransferException(from.getName() + " is already on this sheet");
        }
        if (from.isRetired()) {
            throw new InvalidTransferException("A retired person cannot be transferred");
        }
        List<String> names = new ArrayList<>();
        names.add(from.getName());
        names.addAll(from.getAliasesAsAdded());
        // a person there known by one of their names or aliases: the arriving person merges into them
        Person into = null;
        for (String name : names) {
            Person known = people.findBySheetIdAndNameOrAlias(to, name).orElse(null);
            if (known == null) {
                continue;
            }
            if (into != null && !into.getId().equals(known.getId())) {
                throw new InvalidTransferException("The names of " + from.getName()
                        + " are in use by more than one person on sheet " + to);
            }
            into = known;
        }
        if (into != null && into.isRetired()) {
            throw new InvalidTransferException("A retired person cannot be merged");
        }
        if (from.getContact() != null) {
            Long intoId = into == null ? null : into.getId();
            boolean clash = people.findBySheetIdAndContact(to, from.getContact()).stream()
                    .anyMatch(p -> !p.getId().equals(intoId));
            if (clash) {
                throw new InvalidTransferException("The contact " + from.getContact() + " is already in use on sheet " + to);
            }
        }
        sheets.load(to, by);
        viewers.requireEditor(to, user);

        RollupService.Snapshot beforeHere = rollup.capture(sheetId);
        RollupService.Snapshot beforeThere = rollup.capture(to);

        // the claims, in the order they were added
        List<Claim> moving = claims.findBySheetIdAndPersonIdOrderByIdDesc(sheetId, from.getId()).stream()
                .sorted(Comparator.comparing(Claim::getId)).toList();
        Map<Long, List<ClaimLogEntry>> logsOf = new HashMap<>();
        Map<Long, LocalDate> openedOn = new HashMap<>();
        for (Claim c : moving) {
            List<ClaimLogEntry> entries = logs.findBySheetIdAndClaimIdOrderByIdAsc(sheetId, c.getId());
            logsOf.put(c.getId(), entries);
            entries.stream().filter(e -> e.getStatus() == ClaimStatus.OPEN).findFirst()
                    .ifPresent(e -> openedOn.put(c.getId(), e.getOn()));
        }

        // numbers on the other sheet, in the order the claims were opened
        Map<String, String> renumbered = new HashMap<>();
        Map<Long, String> numberOf = new HashMap<>();
        List<Claim> numbered = moving.stream().filter(c -> c.getNumber() != null)
                .sorted(Comparator.comparing((Claim c) -> openedOn.get(c.getId()),
                        Comparator.nullsLast(Comparator.naturalOrder())).thenComparing(Claim::getId))
                .toList();
        for (Claim c : numbered) {
            String number = sheets.nextClaimNumber(to, c.getPeriodDate());
            numberOf.put(c.getId(), number);
            renumbered.put(c.getNumber(), number);
        }

        Person arrived;
        if (into == null) {
            Person arriving = from.transferTo(to);
            // they go to the end of the other sheet's list
            arriving.setListPosition(people.maxListPosition(to) + 1);
            arriving.setArrivedOn(sheets.today(to));
            arrived = people.saveAndFlush(arriving);
            for (String tag : arrived.getTags()) {
                if (!sheetTags.existsBySheetIdAndTag(to, tag)) {
                    sheetTags.saveAndFlush(new SheetTag(to, tag));
                }
            }
        } else {
            // merged as a merge does: their claims after the other's own, their name and aliases joined
            arrived = into;
            for (String alias : names) {
                arrived.addAlias(alias);
            }
            people.flush();
        }
        for (Claim c : moving) {
            Claim copy = claims.saveAndFlush(c.transferTo(to, arrived.getId(), claims.nextListOrder(),
                    numberOf.get(c.getId()), n -> n == null ? null : renumbered.getOrDefault(n, n)));
            for (String tag : copy.getTags()) {
                if (!sheetTags.existsBySheetIdAndTag(to, tag)) {
                    sheetTags.saveAndFlush(new SheetTag(to, tag));
                }
            }
            for (ClaimLogEntry e : logsOf.get(c.getId())) {
                logs.save(new ClaimLogEntry(to, copy.getId(), e.getStatus(), e.getBy(), e.getOn(), e.getDue()));
            }
            List<ClaimComment> said = comments.findBySheetIdAndClaimIdOrderByIdAsc(sheetId, c.getId());
            for (ClaimComment cc : said) {
                comments.save(new ClaimComment(to, copy.getId(), cc.getBy(), cc.getOn(), cc.getText()));
            }
            List<ClaimLine> itemised = lines.findBySheetIdAndClaimIdOrderByIdAsc(sheetId, c.getId());
            for (ClaimLine l : itemised) {
                lines.save(new ClaimLine(to, copy.getId(), l.getLabel(), l.getQty(), l.getUnit()));
            }
            logs.deleteAll(logsOf.get(c.getId()));
            comments.deleteAll(said);
            lines.deleteAll(itemised);
        }
        logs.flush();
        comments.flush();
        lines.flush();

        // the person leaves this sheet entirely, their plans (and what those made) with them
        List<net.officefloor.hq.app.plan.Plan> theirPlans = plans.findByPersonId(from.getId());
        planClaims.deleteAll(planClaims.findByPlanIdIn(
                theirPlans.stream().map(net.officefloor.hq.app.plan.Plan::getId).toList()));
        planClaims.flush();
        planPauses.deleteAll(planPauses.findByPlanIdIn(
                theirPlans.stream().map(net.officefloor.hq.app.plan.Plan::getId).toList()));
        planPauses.flush();
        planChanges.deleteAll(planChanges.findByPlanIdIn(
                theirPlans.stream().map(net.officefloor.hq.app.plan.Plan::getId).toList()));
        planChanges.flush();
        plans.deleteAll(theirPlans);
        plans.flush();
        // their statements go with them, counted among the receiving person's (before their own)
        statements.carry(from.getId(), to, arrived.getId());
        patrons.deleteAll(patrons.findByPersonIdOrderByIdAsc(from.getId()));
        patrons.deleteAll(patrons.findByPatronIdOrderByIdAsc(from.getId()));
        patrons.flush();
        poolMembers.deleteAll(poolMembers.findByPersonIdOrderByIdAsc(from.getId()));
        poolMembers.flush();
        watches.deleteAll(watches.findByPersonId(from.getId()));
        watches.flush();
        // their snapshot lines go with them
        snapshots.deleteAll(snapshots.findByPersonIdOrderByIdAsc(from.getId()));
        snapshots.flush();
        claims.deleteAll(moving);
        claims.flush();
        String name = from.getName();
        people.delete(from);
        people.flush();

        audit.change("PERSON_TRANSFERRED", sheetId, user, "name=" + name, "to=" + to);
        rollup.record(sheetId, user, beforeHere);
        audit.change("PERSON_TRANSFERRED", to, user, "name=" + name, "from=" + sheetId);
        if (into != null) {
            audit.change("PERSON_MERGED", to, user, "from=" + name, "into=" + arrived.getName());
        }
        rollup.record(to, user, beforeThere);
        return arrived;
    }

    /** Undo the transfer that brought person `id` to this sheet: a steward's action, on the same
     *  sheet-today they arrived. They are transferred back to the sheet they came from by exactly the
     *  rules (and audit lines) of a transfer, and this sheet then records the undo. Refused (writing
     *  nothing) for anyone but a steward, a person who did not arrive by transfer, or on a later day. */
    @Transactional
    public Person undo(String sheetId, String user, Long id) {
        viewers.requireEditor(sheetId, user);
        String by = user.trim();
        if (access.roleOf(sheetId, by) != Role.steward) {
            throw new ActionRefusedException("Only a steward may undo a transfer");
        }
        Person person = people.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, id));
        String origin = person.getOriginSheet();
        if (origin == null || person.getArrivedOn() == null) {
            throw new InvalidTransferException(person.getName() + " did not arrive by a transfer");
        }
        if (!person.getArrivedOn().equals(sheets.today(sheetId))) {
            throw new InvalidTransferException("A transfer can be undone only on the day " + person.getName() + " arrived");
        }
        String name = person.getName();
        RollupService.Snapshot before = rollup.capture(sheetId);
        Person back = transfer(sheetId, user, id, origin);
        audit.change("PERSON_TRANSFER_UNDONE", sheetId, user, "name=" + name, "to=" + origin);
        rollup.record(sheetId, user, before);
        return back;
    }
}
