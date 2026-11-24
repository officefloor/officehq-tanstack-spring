package net.officefloor.hq.app.person;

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
import net.officefloor.hq.app.patron.Patron;
import net.officefloor.hq.app.patron.PatronRepository;
import net.officefloor.hq.app.pool.PoolMemberRepository;
import net.officefloor.hq.app.role.Role;
import net.officefloor.hq.app.role.RoleService;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.SheetService;
import net.officefloor.hq.app.statement.Statement;
import net.officefloor.hq.app.statement.StatementRepository;
import net.officefloor.hq.app.watch.WatchRepository;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * A steward transfers a person to another sheet by id. The person arrives on the other sheet with
 * every grade they were given (and its from-date), their terms, contact and aliases, and their
 * claims with their status, dates, notes, tags, frozen figures, logs and comments. Each claim that
 * had a number receives the other sheet's next number, in the order the claims were opened (by the
 * sheet's today when each was opened, then by the order they were added); figures a statement
 * bound are kept, statements are carried (counted with those of a person they merge into, whose
 * last statement stays theirs, or, having none, becomes the arriving person's), and references are not carried. When the person's
 * name or an alias matches a person already on the other sheet they are merged into that person,
 * as a merge does (claims listed after theirs, name and aliases joined to theirs, audited
 * PERSON_MERGED after the arrival); otherwise a contact already on the other sheet refuses it. The person then leaves this sheet
 * entirely: their claims, patron links (either way), pool memberships, watches, holds and
 * statements are dropped. Audited on each sheet as PERSON_TRANSFERRED, each followed by that
 * sheet's rollup lines. Anyone but a steward, a retired person, or this sheet's own id is refused.
 */
@Service
public class PersonTransferService {

    private final PersonRepository people;
    private final ClaimRepository claims;
    private final ClaimLogRepository log;
    private final ClaimCommentRepository comments;
    private final ClaimLineRepository claimLines;
    private final ClaimService claimService;
    private final SheetTagService sheetTags;
    private final StatementRepository statements;
    private final PatronRepository patrons;
    private final PoolMemberRepository poolMembers;
    private final net.officefloor.hq.app.crew.CrewService crews;
    private final WatchRepository watches;
    private final RoleService roles;
    private final SheetService sheets;
    private final RollupService rollup;
    private final JdbcTemplate jdbc;
    private final Audit audit;
    private final PersonService personService;

    public PersonTransferService(PersonRepository people, ClaimRepository claims, ClaimLogRepository log,
            ClaimCommentRepository comments, ClaimService claimService, SheetTagService sheetTags,
            StatementRepository statements, PatronRepository patrons, PoolMemberRepository poolMembers,
            WatchRepository watches, RoleService roles, SheetService sheets, RollupService rollup,
            JdbcTemplate jdbc, Audit audit, PersonService personService, ClaimLineRepository claimLines,
            net.officefloor.hq.app.crew.CrewService crews) {
        this.crews = crews;
        this.claimLines = claimLines;
        this.personService = personService;
        this.people = people;
        this.claims = claims;
        this.log = log;
        this.comments = comments;
        this.claimService = claimService;
        this.sheetTags = sheetTags;
        this.statements = statements;
        this.patrons = patrons;
        this.poolMembers = poolMembers;
        this.watches = watches;
        this.roles = roles;
        this.sheets = sheets;
        this.rollup = rollup;
        this.jdbc = jdbc;
        this.audit = audit;
    }

    /** Transfer the person to the sheet {@code toSheet}; returns the person as they arrived there. */
    @Transactional
    public Person transfer(String sheetId, String user, long personId, String toSheet) {
        String target = toSheet == null ? "" : toSheet.trim();
        // Both sheets are locked in a fixed order, so two transfers between them never deadlock.
        if (target.isEmpty() || target.length() > 200) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Enter the sheet to transfer to");
        }
        if (target.equals(sheetId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A person cannot be transferred to their own sheet");
        }
        if (sheetId.compareTo(target) < 0) {
            sheets.lock(sheetId, user);
            sheets.lock(target, user);
        } else {
            sheets.lock(target, user);
            sheets.lock(sheetId, user);
        }
        if (roles.roleOf(sheetId, user) != Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only a steward can transfer people");
        }
        Person from = people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        if (from.isRetired()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A retired person cannot be transferred");
        }
        Person match = matchOn(target, from);
        requireFree(target, from, match != null);

        RollupService.Snapshot sourceBefore = rollup.snapshot(sheetId);
        RollupService.Snapshot targetBefore = rollup.snapshot(target);

        Person saved;
        if (match != null) {
            // Merged into the person already there: their name and aliases become that person's aliases.
            match.addAlias(from.getName());
            from.getAliases().forEach(match::addAlias);
            saved = people.saveAndFlush(match);
        } else {
            // The person, as they arrive.
            Person arrived = new Person(target, from.getName(), from.gradeHistory().get(0).getGrade());
            from.gradeHistory().stream().skip(1).forEach(g -> arrived.setGradeFrom(g.getFromDate(), g.getGrade()));
            arrived.setTerms(from.getTerms());
            from.datedTerms().forEach(t -> arrived.setTermsFrom(t.getFromDate(), t.getTerms()));
            arrived.setContact(from.getContact());
            arrived.setTags(from.getTags());
            if (from.getTags() != null) {
                for (String tag : from.getTags().split(",")) {
                    sheetTags.record(target, tag);
                }
            }
            from.getAliases().forEach(arrived::addAlias);
            from.getPastRetirements().forEach(arrived::addPastRetirement);
            arrived.setOriginSheet(sheetId);
            arrived.setArrivedOn(sheets.today(target));
            arrived.setPosition(people.nextPosition(target));
            saved = people.saveAndFlush(arrived);
        }

        // Their claims, in list order (oldest first) so they keep their places relative to each other.
        List<Claim> moving = claims.findBySheetIdAndPersonId(sheetId, from.getId()).stream()
                .sorted(Comparator.comparing(Claim::getListSeq).thenComparing(Claim::getId)).toList();
        Map<Long, List<ClaimLogEntry>> logs = new HashMap<>();
        Map<Long, List<ClaimComment>> notes = new HashMap<>();
        Map<Long, List<ClaimLine>> itemLines = new HashMap<>();
        for (Claim c : moving) {
            itemLines.put(c.getId(), claimLines.findBySheetIdAndClaimIdOrderByIdAsc(sheetId, c.getId()));
            logs.put(c.getId(), log.findBySheetIdAndClaimIdOrderByIdAsc(sheetId, c.getId()));
            notes.put(c.getId(), comments.findBySheetIdAndClaimIdOrderByIdAsc(sheetId, c.getId()));
        }
        Map<Long, Claim> copies = new LinkedHashMap<>();
        for (Claim c : moving) {
            Claim copy = new Claim(target, saved.getId(), c.getAmount(), c.getDate(), c.getNote());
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
            copy.setTags(c.getTags());
            copy.setVoidReason(c.getVoidReason());
            copy.setListSeq(claims.nextListSeq());
            if (c.isStated()) {
                copy.bind(c.getStatedDue(), c.getStatedLate());
            }
            copies.put(c.getId(), copy);
        }

        // Numbers: each claim that had one gets the other sheet's next, in the order they were opened.
        List<Claim> numbered = new ArrayList<>(moving.stream().filter(c -> c.getNumber() != null).toList());
        numbered.sort(Comparator.comparing((Claim c) -> openedOn(c, logs.get(c.getId())),
                Comparator.nullsLast(Comparator.naturalOrder())).thenComparing(Claim::getId));
        Map<String, String> renumbered = new HashMap<>();
        for (Claim c : numbered) {
            Claim copy = copies.get(c.getId());
            claimService.numberArriving(target, user, copy);
            renumbered.put(c.getNumber(), copy.getNumber());
        }
        for (Claim c : moving) {
            Claim copy = copies.get(c.getId());
            copy.setCorrects(c.getCorrects() == null ? null : renumbered.get(c.getCorrects()));
            copy.setSplitFrom(c.getSplitFrom() == null ? null : renumbered.get(c.getSplitFrom()));
        }
        claims.saveAllAndFlush(copies.values());

        for (Claim c : moving) {
            Claim copy = copies.get(c.getId());
            for (ClaimLogEntry e : logs.get(c.getId())) {
                log.save(new ClaimLogEntry(target, copy.getId(), e.getStatus(), e.getChangedBy(), e.getChangedOn(),
                        e.getDue()));
            }
            for (ClaimComment n : notes.get(c.getId())) {
                comments.save(new ClaimComment(target, copy.getId(), n.getText(), n.getWrittenBy(), n.getWrittenOn()));
            }
            for (ClaimLine l : itemLines.get(c.getId())) {
                claimLines.save(new ClaimLine(target, copy.getId(), l.getLabel(), l.getQty(), l.getUnit()));
            }
            if (copy.getTags() != null) {
                for (String tag : copy.getTags().split(",")) {
                    if (!tag.isBlank()) {
                        sheetTags.record(target, tag.trim());
                    }
                }
            }
        }
        log.flush();
        comments.flush();
        claimLines.flush();

        // The person leaves this sheet entirely.
        for (Claim c : moving) {
            log.deleteAll(logs.get(c.getId()));
            comments.deleteAll(notes.get(c.getId()));
            claimLines.deleteAll(itemLines.get(c.getId()));
        }
        log.flush();
        comments.flush();
        claimLines.flush();
        claims.deleteAll(moving);
        claims.flush();
        for (Patron link : patrons.findBySheetIdOrderByIdAsc(sheetId)) {
            if (link.getPersonId().equals(from.getId()) || link.getPatronId().equals(from.getId())) {
                patrons.delete(link);
            }
        }
        patrons.flush();
        poolMembers.deleteAll(poolMembers.findByPersonIdOrderByIdAsc(from.getId()));
        poolMembers.flush();
        watches.deleteAll(watches.findByPersonIdOrderByIdAsc(from.getId()));
        watches.flush();
        // Their statements go with them: counted with the person they merge into, whose last
        // statement stays their own (or, having none, becomes the arriving person's).
        List<Statement> fromStatements = statements.findBySheetIdAndPersonId(sheetId, from.getId()).stream()
                .sorted(Comparator.comparing(Statement::getId)).toList();
        boolean savedHasOwn = !statements.findBySheetIdAndPersonId(target, saved.getId()).isEmpty();
        List<Statement> arrivingStatements = fromStatements.stream()
                .map(s -> s.movedTo(target, saved.getId(), savedHasOwn)).toList();
        statements.saveAllAndFlush(arrivingStatements);
        statements.deleteAll(fromStatements);
        statements.flush();
        jdbc.update("DELETE FROM period_person_total WHERE person_id = ?", from.getId());
        jdbc.update("DELETE FROM period_person_carried WHERE person_id = ?", from.getId());
        jdbc.update("DELETE FROM period_person_opening WHERE person_id = ?", from.getId());
        String name = from.getName();
        crews.removed(from.getId());
        people.delete(from);
        people.flush();

        audit.recordOnCommit("PERSON_TRANSFERRED sheet=" + sheetId + " by=" + user + " name=" + name + " to=" + target);
        rollup.recordChanges(sheetId, user, sourceBefore);
        audit.recordOnCommit("PERSON_TRANSFERRED sheet=" + target + " by=" + user + " name=" + name + " from=" + sheetId);
        if (match != null) {
            audit.recordOnCommit("PERSON_MERGED sheet=" + target + " by=" + user + " from=" + name
                    + " into=" + saved.getName());
        }
        rollup.recordChanges(target, user, targetBefore);
        return saved;
    }

    /**
     * Undo a transfer on the sheet it brought the person to: on the same sheet-today they arrived, a
     * steward transfers them back to the sheet they came from by the transfer's own rules and lines,
     * then this sheet audits PERSON_TRANSFER_UNDONE followed by its rollup lines. Anyone but a
     * steward, any later day, or a person who did not arrive by transfer is refused.
     */
    @Transactional
    public Person undo(String sheetId, String user, long personId) {
        if (roles.roleOf(sheetId, user) != Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only a steward can undo a transfer");
        }
        Person person = people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        String origin = person.getOriginSheet();
        if (origin == null || person.getArrivedOn() == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "That person did not arrive by a transfer");
        }
        if (!person.getArrivedOn().equals(sheets.today(sheetId))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "A transfer can only be undone on the day the person arrived");
        }
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        String name = person.getName();
        Person back = transfer(sheetId, user, personId, origin);
        audit.recordOnCommit("PERSON_TRANSFER_UNDONE sheet=" + sheetId + " by=" + user + " name=" + name
                + " to=" + origin);
        rollup.recordChanges(sheetId, user, before);
        return back;
    }

    /**
     * The person on the other sheet whose name or alias matches the arriving person's name or any
     * alias (ignoring case), whom the arriving person is merged into; null when none matches. Names
     * matching more than one person there, or a retired person there, refuse the transfer.
     */
    private Person matchOn(String target, Person person) {
        Person match = null;
        for (String n : names(person)) {
            Person found = people.findBySheetIdAndNameOrAlias(target, n).orElse(null);
            if (found == null) {
                continue;
            }
            if (match != null && !match.getId().equals(found.getId())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "That person's names match more than one person on the other sheet");
            }
            match = found;
        }
        if (match != null && match.isRetired()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A retired person cannot be merged");
        }
        return match;
    }

    private static List<String> names(Person person) {
        List<String> names = new ArrayList<>();
        names.add(person.getName());
        names.addAll(person.getAliases());
        return names;
    }

    /**
     * Refuses the transfer when the person's name or any alias is used elsewhere in the other sheet's
     * tree, or (when they arrive as a new person) their contact is already on the other sheet.
     */
    private void requireFree(String target, Person person, boolean merging) {
        // They may not arrive using a name any other sheet of the target's tree already uses.
        personService.requireFreeInTree(target, names(person), person.getId());
        if (!merging && person.getContact() != null
                && people.existsBySheetIdAndContactAndIdNot(target, person.getContact(), -1L)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "That contact is already on the other sheet");
        }
    }

    /** The sheet's today when the claim was opened: its first logged status past DRAFT. */
    private static LocalDate openedOn(Claim c, List<ClaimLogEntry> lines) {
        return lines.stream().filter(e -> e.getStatus() != ClaimStatus.DRAFT).map(ClaimLogEntry::getChangedOn)
                .findFirst().orElse(null);
    }
}
