package net.officefloor.hq.app.transfer;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.access.AccessService;
import net.officefloor.hq.app.access.Role;
import net.officefloor.hq.app.claim.ClaimService;
import net.officefloor.hq.app.patron.PatronRepository;
import net.officefloor.hq.app.period.PeriodPersonTotalRepository;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonAlias;
import net.officefloor.hq.app.person.PersonAliasRepository;
import net.officefloor.hq.app.person.PersonNotFoundException;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.pool.PoolMemberRepository;
import net.officefloor.hq.app.sheet.SheetService;
import net.officefloor.hq.app.statement.StatementBindingRepository;
import net.officefloor.hq.app.statement.StatementRepository;
import net.officefloor.hq.app.statement.StatementService;
import net.officefloor.hq.app.watch.PersonWatchRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * A steward transfers a person to another sheet, by its id. The person arrives there with every
 * grade they were given (each with its from-date), their terms, contact and aliases, and their
 * claims (see {@link ClaimService#transferAll}), each keeping the figure a statement bound it to,
 * and their statements (see {@link StatementService#carry}); claim references are not carried.
 * They leave this sheet entirely: patron links either way, pool memberships, fixed period totals,
 * holds and watches are dropped.
 * This sheet writes PERSON_TRANSFERRED name=<name> to=<sheet id>, the other PERSON_TRANSFERRED
 * name=<name> from=<sheet id>. When a person on the other sheet already has the person's name or
 * one of their aliases (as names are compared), the arriving person is merged into them as a merge
 * does: their claims are listed after that person's, their name and aliases join that person's
 * aliases, and their grades, terms and contact are dropped; the other sheet then also writes
 * PERSON_MERGED from=<name> into=<name>. Refused for anyone but a steward, a retired person (or one
 * to be merged into), this sheet's own id, an archived sheet, or (when not merging) when the
 * person's contact is already on the other sheet.
 */
@Service
public class PersonTransferService {

    private final PersonRepository people;
    private final PersonAliasRepository aliases;
    private final ClaimService claims;
    private final PatronRepository patrons;
    private final PoolMemberRepository poolMembers;
    private final StatementRepository statements;
    private final StatementBindingRepository bindings;
    private final StatementService statementService;
    private final PersonWatchRepository watches;
    private final net.officefloor.hq.app.rollup.SnapshotLineRepository snapshotLines;
    private final PeriodPersonTotalRepository periodTotals;
    private final SheetService sheets;
    private final AccessService access;
    private final Audit audit;
    private final net.officefloor.hq.app.crew.CrewService crews;

    public PersonTransferService(PersonRepository people, PersonAliasRepository aliases, ClaimService claims,
            PatronRepository patrons, PoolMemberRepository poolMembers, StatementRepository statements,
            StatementBindingRepository bindings, PersonWatchRepository watches,
            net.officefloor.hq.app.rollup.SnapshotLineRepository snapshotLines,
            PeriodPersonTotalRepository periodTotals, SheetService sheets, AccessService access, Audit audit,
            StatementService statementService, net.officefloor.hq.app.crew.CrewService crews) {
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
        this.sheets = sheets;
        this.access = access;
        this.audit = audit;
    }

    /**
     * Checks what can be checked before either sheet is locked: the person, who asks, and the other
     * sheet's id. An id never used starts an empty sheet, as loading it would. Returns the other
     * sheet's id as kept.
     */
    @Transactional
    public String checkTarget(String sheet, String user, Long id, String to) {
        Person person = people.findByIdAndSheetId(id, sheet)
                .orElseThrow(() -> new PersonNotFoundException(sheet, id));
        if (access.roleOf(sheet, user) != Role.steward) {
            throw new PersonTransferRefusedException("Only a steward may transfer a person");
        }
        if (person.isRetired()) {
            throw new PersonTransferRefusedException("A retired person cannot be transferred");
        }
        String target = to == null ? "" : to.strip();
        if (target.isEmpty()) {
            throw new PersonTransferRefusedException("Name the sheet to transfer to");
        }
        if (target.equals(sheet)) {
            throw new PersonTransferRefusedException("A person cannot be transferred to their own sheet");
        }
        if (!sheets.exists(target)) {
            sheets.load(target, user.strip());
        }
        if (sheets.archived(target)) {
            throw new PersonTransferRefusedException("Sheet " + target + " is archived");
        }
        return target;
    }

    /** A transfer to undo: the person's name and the sheet they came from. */
    public record Undo(String name, String to) {
    }

    /**
     * Checks that the person's transfer here may be undone: by a steward, of a person who arrived by
     * transfer, on the sheet-today they arrived. Returns the person's name and the sheet they came from.
     */
    @Transactional
    public Undo checkUndo(String sheet, String user, Long id) {
        Person person = people.findByIdAndSheetId(id, sheet)
                .orElseThrow(() -> new PersonNotFoundException(sheet, id));
        if (access.roleOf(sheet, user) != Role.steward) {
            throw new PersonTransferRefusedException("Only a steward may undo a transfer");
        }
        String origin = person.getOriginSheet();
        if (origin == null || origin.isBlank()) {
            throw new PersonTransferRefusedException("This person did not arrive by transfer");
        }
        if (person.getAddedOn() == null || !person.getAddedOn().equals(sheets.today(sheet))) {
            throw new PersonTransferRefusedException("A transfer can only be undone on the day it arrived");
        }
        checkTarget(sheet, user, id, origin);
        return new Undo(person.getName(), origin);
    }

    /** Writes this sheet's PERSON_TRANSFER_UNDONE line, once the person has been transferred back. */
    public void recordUndone(String sheet, String user, Undo undo) {
        audit.recordOnCommit("PERSON_TRANSFER_UNDONE sheet=" + sheet + " by=" + user.strip() + " name="
                + undo.name() + " to=" + undo.to());
    }

    /** Transfers the person to sheet {@code to}; both sheets are locked by the caller. Returns the person as they arrive. */
    @Transactional
    public Person transfer(String sheet, String user, Long id, String to) {
        String target = checkTarget(sheet, user, id, to);
        Person from = people.findByIdAndSheetId(id, sheet)
                .orElseThrow(() -> new PersonNotFoundException(sheet, id));
        List<PersonAlias> own = aliases.findBySheetIdAndPersonIdOrderByIdAsc(sheet, from.getId());

        // a person on the other sheet already known by a name the person is known by: they merge
        List<String> names = new ArrayList<>();
        names.add(from.getName());
        own.forEach(a -> names.add(a.getAlias()));
        Person into = null;
        for (String name : names) {
            String key = Person.keyOf(name);
            into = people.findBySheetIdAndNameKey(target, key)
                    .or(() -> aliases.findFirstBySheetIdAndAliasKeyOrderByIdAsc(target, key)
                            .flatMap(a -> people.findByIdAndSheetId(a.getPersonId(), target)))
                    .orElse(null);
            if (into != null) {
                break;
            }
        }
        if (into != null && into.isRetired()) {
            throw new PersonTransferRefusedException("A retired person cannot be merged");
        }
        if (into == null && from.getContact() != null
                && people.findBySheetIdAndContact(target, from.getContact()).isPresent()) {
            throw new PersonTransferRefusedException("The contact " + from.getContact() + " is already in use on sheet " + target);
        }

        Person arrived;
        if (into != null) {
            // merged as a merge does: claims after theirs, aliases and name joined to theirs
            arrived = into;
            for (PersonAlias a : own) {
                aliases.save(new PersonAlias(target, into.getId(), a.getAlias()));
            }
            aliases.save(new PersonAlias(target, into.getId(), from.getName()));
            aliases.flush();
        } else {
            arrived = arrive(sheet, target, from, own);
        }

        claims.transferAll(sheet, from.getId(), target, arrived.getId());

        // the person leaves this sheet entirely
        aliases.deleteAll(own);
        patrons.deleteAll(patrons.findByPersonIdOrderByIdAsc(from.getId()));
        patrons.deleteAll(patrons.findByPatronIdOrderByIdAsc(from.getId()));
        poolMembers.deleteAll(poolMembers.findByPersonIdOrderByIdAsc(from.getId()));
        crews.leave(from.getId());
        statementService.carry(sheet, from.getId(), target, arrived.getId());
        watches.deleteAll(watches.findByPersonIdOrderByIdAsc(from.getId()));
        snapshotLines.deleteAll(snapshotLines.findByPersonIdOrderByIdAsc(from.getId()));
        snapshotLines.flush();
        periodTotals.deleteAll(periodTotals.findByPersonId(from.getId()));
        aliases.flush();
        patrons.flush();
        poolMembers.flush();
        statements.flush();
        bindings.flush();
        watches.flush();
        periodTotals.flush();

        String name = from.getName();
        people.delete(from);
        people.flush();
        String by = " by=" + user.strip() + " name=" + name;
        audit.recordOnCommit("PERSON_TRANSFERRED sheet=" + sheet + by + " to=" + target);
        audit.recordOnCommit("PERSON_TRANSFERRED sheet=" + target + by + " from=" + sheet);
        if (into != null) {
            audit.recordOnCommit("PERSON_MERGED sheet=" + target + " by=" + user.strip() + " from=" + name
                    + " into=" + into.getName());
        }
        return arrived;
    }

    /** The person as they arrive on sheet {@code target}, with their grades, terms, contact and aliases. */
    private Person arrive(String sheet, String target, Person from, List<PersonAlias> own) {
        Person arrived = new Person(target, from.getName(), from.getFirstGrade());
        for (Map.Entry<LocalDate, net.officefloor.hq.app.person.Grade> g : from.getGradesFrom().entrySet()) {
            arrived.setGradeFrom(g.getValue(), g.getKey());
        }
        arrived.setTerms(from.getTerms());
        for (net.officefloor.hq.app.person.PersonTerms t : from.getTermsFrom()) {
            arrived.setTermsFrom(t.getTerms(), t.getFrom());
        }
        arrived.setContact(from.getContact());
        arrived.setOriginSheet(sheet);
        arrived.setAddedOn(sheets.today(target));
        Integer last = people.maxPosition(target);
        arrived.setPosition(last == null ? 1 : last + 1);
        arrived = people.saveAndFlush(arrived);
        for (PersonAlias a : own) {
            aliases.save(new PersonAlias(target, arrived.getId(), a.getAlias()));
        }
        aliases.flush();
        return arrived;
    }
}
