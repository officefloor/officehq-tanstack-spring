package net.officefloor.hq.app.merge;

import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.access.AccessService;
import net.officefloor.hq.app.access.Role;
import net.officefloor.hq.app.claim.ClaimService;
import net.officefloor.hq.app.patron.Patron;
import net.officefloor.hq.app.patron.PatronRepository;
import net.officefloor.hq.app.period.PeriodPersonTotal;
import net.officefloor.hq.app.period.PeriodPersonTotalRepository;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonAlias;
import net.officefloor.hq.app.person.PersonAliasRepository;
import net.officefloor.hq.app.person.PersonNotFoundException;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.pool.PoolMember;
import net.officefloor.hq.app.pool.PoolMemberRepository;
import net.officefloor.hq.app.statement.StatementBindingRepository;
import net.officefloor.hq.app.statement.StatementRepository;
import net.officefloor.hq.app.statement.StatementService;
import net.officefloor.hq.app.watch.PersonWatchRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * A steward merges a person into another on the same sheet, writing PERSON_MERGED from=<name>
 * into=<name>. The merged person's claims move to the other (numbers and dates kept, listed after the
 * other's claims in the order they were added, each keeping the figure a statement bound it to);
 * their name and aliases become aliases of the other; their patrons are added to the other's (not the other themselves, no
 * repeats); anyone naming them as patron names the other instead (no repeats); their pool memberships
 * move to the other (shares added where the other is already a member); their fixed period totals add
 * to the other's; their statements count among the other's (whose own last statement stays their
 * last, or, having none, becomes the merged person's). Their holds, watchers and contact are
 * dropped, and they leave the sheet.
 * Refused for anyone but a steward, for the same person, or when either is retired.
 * <p>
 * The steward who made the last merge into a person may undo it on the same sheet's today, writing
 * PERSON_MERGE_UNDONE name=<the person restored> from=<the person merged into>: the merged person is
 * back at the end of the list with the claims that came from them (as they are now) and their own
 * aliases; patron, pool and other changes stay.
 */
@Service
public class PersonMergeService {

    private final PersonRepository people;
    private final PersonAliasRepository aliases;
    private final ClaimService claims;
    private final PatronRepository patrons;
    private final PoolMemberRepository poolMembers;
    private final net.officefloor.hq.app.crew.CrewService crews;
    private final net.officefloor.hq.app.opening.OpeningService openings;
    private final StatementRepository statements;
    private final StatementBindingRepository bindings;
    private final StatementService statementService;
    private final PersonWatchRepository watches;
    private final net.officefloor.hq.app.rollup.SnapshotLineRepository snapshotLines;
    private final PeriodPersonTotalRepository periodTotals;
    private final AccessService access;
    private final Audit audit;
    private final PersonMergeRepository merges;
    private final net.officefloor.hq.app.sheet.SheetService sheets;

    public PersonMergeService(PersonRepository people, PersonAliasRepository aliases, ClaimService claims,
            PatronRepository patrons, PoolMemberRepository poolMembers, StatementRepository statements,
            StatementBindingRepository bindings, PersonWatchRepository watches,
            net.officefloor.hq.app.rollup.SnapshotLineRepository snapshotLines,
            PeriodPersonTotalRepository periodTotals, AccessService access, Audit audit,
            StatementService statementService, net.officefloor.hq.app.crew.CrewService crews,
            net.officefloor.hq.app.opening.OpeningService openings, PersonMergeRepository merges,
            net.officefloor.hq.app.sheet.SheetService sheets) {
        this.merges = merges;
        this.sheets = sheets;
        this.openings = openings;
        this.crews = crews;
        this.statementService = statementService;
        this.people = people;
        this.aliases = aliases;
        this.claims = claims;
        this.patrons = patrons;
        this.poolMembers = poolMembers;
        this.statements = statements;
        this.bindings = bindings;
        this.watches = watches;
        this.snapshotLines = snapshotLines;
        this.periodTotals = periodTotals;
        this.access = access;
        this.audit = audit;
    }

    /** Merges person {@code fromId} into person {@code intoId}; returns the person merged into. */
    @Transactional
    public Person merge(String sheet, String user, Long fromId, Long intoId) {
        Person from = people.findByIdAndSheetId(fromId, sheet)
                .orElseThrow(() -> new PersonNotFoundException(sheet, fromId));
        if (intoId == null) {
            throw new PersonMergeRefusedException("Choose a person to merge into");
        }
        Person into = people.findByIdAndSheetId(intoId, sheet)
                .orElseThrow(() -> new PersonMergeRefusedException("No such person to merge into"));
        if (access.roleOf(sheet, user) != Role.steward) {
            throw new PersonMergeRefusedException("Only a steward may merge people");
        }
        if (from.getId().equals(into.getId())) {
            throw new PersonMergeRefusedException("A person cannot be merged into themselves");
        }
        if (from.isRetired() || into.isRetired()) {
            throw new PersonMergeRefusedException("A retired person cannot be merged");
        }

        // claims
        java.util.Map<Long, Long> movedClaims = claims.moveAll(sheet, from.getId(), into.getId());

        // name and aliases become aliases of the other
        java.util.Set<Long> movedAliases = new java.util.HashSet<>();
        for (PersonAlias a : aliases.findBySheetIdAndPersonIdOrderByIdAsc(sheet, from.getId())) {
            a.moveTo(into.getId());
            movedAliases.add(a.getId());
        }
        PersonAlias nameAlias = aliases.saveAndFlush(new PersonAlias(sheet, into.getId(), from.getName()));

        // patrons the merged person names are added to the other's
        for (Patron p : patrons.findByPersonIdOrderByIdAsc(from.getId())) {
            Long patron = p.getPatronId();
            patrons.delete(p);
            if (!patron.equals(into.getId()) && !patrons.existsByPersonIdAndPatronId(into.getId(), patron)) {
                patrons.save(new Patron(sheet, into.getId(), patron));
            }
        }
        patrons.flush();
        // anyone naming the merged person names the other instead
        for (Patron p : patrons.findByPatronIdOrderByIdAsc(from.getId())) {
            if (p.getPersonId().equals(into.getId())
                    || patrons.existsByPersonIdAndPatronId(p.getPersonId(), into.getId())) {
                patrons.delete(p);
            } else {
                p.namePatron(into.getId());
            }
            patrons.flush();
        }

        // pool memberships
        for (PoolMember m : poolMembers.findByPersonIdOrderByIdAsc(from.getId())) {
            var existing = poolMembers.findByPoolIdAndPersonId(m.getPoolId(), into.getId());
            if (existing.isPresent()) {
                existing.get().addShare(m.getShare());
                poolMembers.delete(m);
            } else {
                m.moveTo(into.getId());
            }
        }
        poolMembers.flush();

        // crews: led by and joined as the other
        crews.merge(from.getId(), into.getId());

        // opening balances go to the other
        openings.move(sheet, from.getId(), into.getId());

        // fixed period totals
        for (PeriodPersonTotal t : periodTotals.findByPersonId(from.getId())) {
            var existing = periodTotals.findByPeriodIdAndPersonId(t.getPeriodId(), into.getId());
            if (existing.isPresent()) {
                existing.get().add(t.getTotal());
                existing.get().addCarried(t.getCarried());
                periodTotals.delete(t);
            } else {
                periodTotals.save(new PeriodPersonTotal(t.getPeriodId(), into.getId(), t.getTotal(), t.getCarried()));
                periodTotals.delete(t);
            }
        }
        periodTotals.flush();

        // statements carried to the other; dropped: watchers (holds and contact go with the person)
        statementService.carry(sheet, from.getId(), sheet, into.getId());
        watches.deleteAll(watches.findByPersonIdOrderByIdAsc(from.getId()));
        snapshotLines.deleteAll(snapshotLines.findByPersonIdOrderByIdAsc(from.getId()));
        snapshotLines.flush();
        statements.flush();
        bindings.flush();
        watches.flush();

        String fromName = from.getName();
        // the merged person is kept, hidden, so the merge can be undone the same day
        from.hideAsMergedInto(into.getId());
        people.flush();
        merges.save(new PersonMerge(sheet, from.getId(), into.getId(), user.strip(), sheets.today(sheet),
                nameAlias.getId(), movedClaims, movedAliases));
        audit.recordOnCommit("PERSON_MERGED sheet=" + sheet + " by=" + user.strip() + " from=" + fromName
                + " into=" + into.getName());
        return into;
    }

    /** Undoes the last merge into person {@code intoId}; returns the person restored. */
    @Transactional
    public Person undo(String sheet, String user, Long intoId) {
        Person into = people.findByIdAndSheetId(intoId, sheet)
                .orElseThrow(() -> new PersonNotFoundException(sheet, intoId));
        PersonMerge merge = merges.findFirstBySheetIdAndIntoIdOrderByIdDesc(sheet, into.getId())
                .filter(m -> !m.isUndone())
                .orElseThrow(() -> new PersonMergeRefusedException("There is no merge to undo"));
        if (!merge.getMergedBy().equals(user.strip())) {
            throw new PersonMergeRefusedException("Only the steward who made the merge may undo it");
        }
        if (access.roleOf(sheet, user) != Role.steward) {
            throw new PersonMergeRefusedException("Only a steward may undo a merge");
        }
        if (!merge.getMergedOn().equals(sheets.today(sheet))) {
            throw new PersonMergeRefusedException("A merge may only be undone on the day it was made");
        }
        Person from = people.findMergedByIdAndSheetId(merge.getFromId(), sheet)
                .orElseThrow(() -> new PersonMergeRefusedException("There is no merge to undo"));

        // the alias the name became goes; the name must be free on the sheet
        if (merge.getNameAliasId() != null) {
            aliases.findById(merge.getNameAliasId()).ifPresent(aliases::delete);
            aliases.flush();
        }
        String key = Person.keyOf(from.getName());
        if (people.findBySheetIdAndNameKey(sheet, key).isPresent() || aliases.existsBySheetIdAndAliasKey(sheet, key)) {
            throw new PersonMergeRefusedException("The name " + from.getName() + " is taken");
        }

        Integer max = people.maxPosition(sheet);
        from.restoreFromMerge(max == null ? 1 : max + 1);
        people.flush();

        // their own aliases leave the other's
        for (Long aliasId : merge.getAliases()) {
            aliases.findById(aliasId)
                    .filter(a -> sheet.equals(a.getSheetId()) && into.getId().equals(a.getPersonId()))
                    .ifPresent(a -> a.moveTo(from.getId()));
        }
        aliases.flush();

        // the claims that came from them go back as they are now
        claims.moveBack(sheet, merge.getClaims(), into.getId(), from.getId());

        merge.markUndone();
        merges.flush();
        audit.recordOnCommit("PERSON_MERGE_UNDONE sheet=" + sheet + " by=" + user.strip() + " name="
                + from.getName() + " from=" + into.getName());
        return from;
    }
}
