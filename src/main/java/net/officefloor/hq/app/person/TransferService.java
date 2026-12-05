package net.officefloor.hq.app.person;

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
import net.officefloor.hq.app.claim.RetiredNumber;
import net.officefloor.hq.app.claim.RetiredNumberRepository;
import net.officefloor.hq.app.patron.PatronageRepository;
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
 * Transferring a person to another sheet. The person arrives there with every grade (and its
 * from-date), their terms, contact and aliases, and their claims with their status, dates, notes,
 * tags, frozen figures, logs and comments. Each claim that had a number takes the next number of
 * the other sheet, in the order the claims were opened (by the sheet's today when each was opened,
 * then by the order they were added); a figure a statement bound is kept, their statements go with
 * them (counted with those of a person they are merged into, whose last statement stays theirs), and
 * references are not carried. The person leaves this sheet entirely: their patron links (either
 * way), pool memberships, holds and watches are dropped. When a person on the
 * other sheet goes by one of their names or aliases, they are merged into that person instead, as a
 * merge does: their claims are listed after the other's, their name and aliases become the other's
 * aliases, and their grades, terms and contact are dropped.
 */
@Service
public class TransferService {

    private static final Pattern SHEET_ID = Pattern.compile("[A-Za-z0-9._-]{1,100}");

    private final PersonRepository people;
    private final ClaimRepository claims;
    private final ClaimLogRepository logs;
    private final ClaimCommentRepository comments;
    private final ClaimLineRepository lines;
    private final net.officefloor.hq.app.claim.ClaimShareRepository shares;
    private final ClaimService claimService;
    private final RetiredNumberRepository retiredNumbers;
    private final PatronageRepository patronages;
    private final PoolMemberRepository members;
    private final StatementRepository statements;
    private final WatchRepository watches;
    private final SheetService sheets;
    private final SheetRepository sheetRows;
    private final SettingsService settings;
    private final RollupService rollup;
    private final Audit audit;

    public TransferService(PersonRepository people, ClaimRepository claims, ClaimLogRepository logs,
            ClaimCommentRepository comments, ClaimLineRepository lines, ClaimService claimService, RetiredNumberRepository retiredNumbers,
            PatronageRepository patronages, PoolMemberRepository members, StatementRepository statements,
            WatchRepository watches, SheetService sheets, SheetRepository sheetRows, SettingsService settings,
            RollupService rollup, Audit audit, net.officefloor.hq.app.claim.ClaimShareRepository shares) {
        this.shares = shares;
        this.people = people;
        this.claims = claims;
        this.logs = logs;
        this.comments = comments;
        this.lines = lines;
        this.claimService = claimService;
        this.retiredNumbers = retiredNumbers;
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
     * A steward transfers the person to the sheet {@code toSheet}, auditing PERSON_TRANSFERRED on
     * each sheet, each followed by that sheet's rollup lines. Refused (403) for anyone but a steward;
     * (422) for a blank or malformed sheet id; (409) for this sheet's own id, an archived sheet, a
     * retired person, a contact already on the other sheet (unless merged), names or aliases
     * belonging to more than one person there, or a retired person there to merge into; (404) when the person is
     * not on this sheet.
     */
    @Transactional
    public void transfer(String sheetId, String user, long personId, String toSheet) {
        String target = toSheet == null ? "" : toSheet.trim();
        if (!SHEET_ID.matcher(target).matches()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Give the id of the sheet to transfer to");
        }
        sheets.load(sheetId, user);
        if (settings.roleOf(sheetId, user) != Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only a steward can transfer a person");
        }
        if (target.equals(sheetId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A person cannot be transferred to their own sheet");
        }
        if (sheets.isArchived(target)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The other sheet is archived");
        }
        sheets.load(target, user);
        // Both sheets' rows locked, always in the same order, so two transfers cannot deadlock.
        if (sheetId.compareTo(target) < 0) {
            sheetRows.lockById(sheetId);
            sheetRows.lockById(target);
        } else {
            sheetRows.lockById(target);
            sheetRows.lockById(sheetId);
        }

        Person from = people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        if (from.isRetired()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A retired person cannot be transferred");
        }
        // A person on the other sheet going by a name or alias of theirs: they are merged into them.
        Person into = null;
        for (String key : from.nameKeys()) {
            for (Person p : people.findGoingBy(target, key)) {
                if (into != null && !into.getId().equals(p.getId())) {
                    throw new ResponseStatusException(HttpStatus.CONFLICT,
                            "The person's names and aliases belong to more than one person on the other sheet");
                }
                into = p;
            }
        }
        if (into != null && into.isRetired()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A retired person cannot be merged");
        }
        if (into == null && from.getContact() != null && people.existsBySheetIdAndContact(target, from.getContact())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The person's contact is already on the other sheet");
        }

        RollupService.Snapshot sourceBefore = rollup.snapshot(sheetId);
        RollupService.Snapshot targetBefore = rollup.snapshot(target);

        // The person arrives on the other sheet, or their claims go to the person they are merged into.
        Person arrived = into != null ? into
                : people.saveAndFlush(from.copyTo(target, people.nextListPosition(target), sheets.today(target, user)));

        // Their claims, in the order they are listed (oldest first), each listed anew on the other sheet.
        List<Claim> theirs = new ArrayList<>(claims.lockBySheetIdAndPersonId(sheetId, from.getId()));
        theirs.sort(Comparator.comparing(Claim::getListOrder, Comparator.nullsFirst(Comparator.naturalOrder()))
                .thenComparing(Claim::getId));
        Map<Long, Claim> copies = new HashMap<>();
        Map<Long, List<ClaimLogEntry>> logsOf = new HashMap<>();
        for (Claim c : theirs) {
            Claim moved = c.transferredTo(target, arrived.getId(), claims.nextListOrder());
            moved.bindAs(c);
            Claim copy = claims.save(moved);
            copies.put(c.getId(), copy);
            logsOf.put(c.getId(), logs.findBySheetIdAndClaimIdOrderByIdAsc(sheetId, c.getId()));
        }
        claims.flush();

        // Each claim that had a number takes the next of the other sheet, in the order they were opened.
        Map<String, String> renumbered = new HashMap<>();
        List<Claim> numbered = theirs.stream()
                .filter(c -> c.getNumber() != null)
                .sorted(Comparator.comparing((Claim c) -> openedOn(c, logsOf.get(c.getId())),
                        Comparator.nullsLast(Comparator.naturalOrder())).thenComparing(Claim::getId))
                .toList();
        for (Claim c : numbered) {
            Claim copy = copies.get(c.getId());
            claimService.number(target, user, copy);
            renumbered.put(c.getNumber(), copy.getNumber());
            if (c.getNumberSeq() != null) {
                // Its number on this sheet is never given again.
                retiredNumbers.save(new RetiredNumber(sheetId, c.getNumberSeq(), c.getNumberSeqN()));
            }
        }
        for (Claim c : theirs) {
            Claim copy = copies.get(c.getId());
            copy.renameLinks(c.getCorrects() == null ? null : renumbered.getOrDefault(c.getCorrects(), c.getCorrects()),
                    c.getSplitFrom() == null ? null : renumbered.getOrDefault(c.getSplitFrom(), c.getSplitFrom()));
            claims.save(copy);
        }
        claims.flush();

        // Their logs and comments go with them.
        for (Claim c : theirs) {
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
        }
        logs.flush();
        comments.flush();
        lines.flush();

        // The person leaves this sheet entirely.
        for (Claim c : theirs) {
            logs.deleteAll(logsOf.get(c.getId()));
            comments.deleteAll(comments.findBySheetIdAndClaimIdOrderByIdAsc(sheetId, c.getId()));
            lines.deleteAll(lines.findBySheetIdAndClaimIdOrderByIdAsc(sheetId, c.getId()));
            // the shares of their claims stay behind with no one to hold them
            shares.deleteAll(shares.findBySheetIdAndClaimIdOrderByIdAsc(sheetId, c.getId()));
        }
        // so do the shares they hold of others' claims
        shares.deleteAll(shares.findBySheetIdAndPersonId(sheetId, from.getId()));
        shares.flush();
        logs.flush();
        comments.flush();
        lines.flush();
        claims.deleteAll(theirs);
        claims.flush();
        patronages.deleteAll(patronages.findByPersonIdOrderByIdAsc(from.getId()));
        patronages.deleteAll(patronages.findByPatronIdOrderByIdAsc(from.getId()));
        patronages.flush();
        members.deleteAll(members.findByPersonIdOrderByIdAsc(from.getId()));
        members.flush();
        statements.carry(statements.findBySheetIdAndPersonIdOrderByIdAsc(sheetId, from.getId()), target, arrived.getId());
        watches.deleteAll(watches.findByPersonIdOrderByIdAsc(from.getId()));
        watches.flush();
        String name = from.getName();
        List<String> fromAliases = from.getAliases();
        people.delete(from);
        people.flush();

        // Merged: their name and aliases become the other's aliases (as a merge does).
        if (into != null) {
            into.addAlias(name);
            fromAliases.forEach(into::addAlias);
            arrived = people.saveAndFlush(into);
        }

        audit.change("PERSON_TRANSFERRED", sheetId, user, "name=" + name, "to=" + target);
        rollup.audit(sheetId, user, sourceBefore);
        audit.change("PERSON_TRANSFERRED", target, user, "name=" + name, "from=" + sheetId);
        if (into != null) {
            audit.change("PERSON_MERGED", target, user, "from=" + name, "into=" + arrived.getName());
        }
        rollup.audit(target, user, targetBefore);
    }

    /**
     * A steward undoes the transfer that brought the person to this sheet, on the same sheet-today
     * they arrived: the person is transferred back to the sheet they came from, exactly as
     * {@link #transfer} does, and this sheet then audits PERSON_TRANSFER_UNDONE followed by its
     * rollup lines (against the figures before the undo). Refused (403) for anyone but a steward;
     * (409) for a person who did not arrive by transfer, on any later day, or when the transfer back
     * is refused; (404) when the person is not on this sheet.
     */
    @Transactional
    public void undo(String sheetId, String user, long personId) {
        sheets.load(sheetId, user);
        if (settings.roleOf(sheetId, user) != Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only a steward can undo a transfer");
        }
        Person person = people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        String origin = person.getOriginSheetId();
        LocalDate arrived = person.getArrivedOn();
        if (origin == null || arrived == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The person did not arrive by transfer");
        }
        if (!arrived.equals(sheets.today(sheetId, user))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A transfer can be undone only on the day the person arrived");
        }
        String name = person.getName();
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        transfer(sheetId, user, personId, origin);
        audit.change("PERSON_TRANSFER_UNDONE", sheetId, user, "name=" + name, "to=" + origin);
        rollup.audit(sheetId, user, before);
    }

    /** The sheet's today when the claim was (first) opened, from its log; null when the log does not say. */
    private static LocalDate openedOn(Claim claim, List<ClaimLogEntry> log) {
        return log.stream()
                .filter(e -> e.getStatus() == ClaimStatus.OPEN)
                .map(ClaimLogEntry::getChangedOn)
                .filter(Objects::nonNull)
                .findFirst()
                .orElse(null);
    }
}
