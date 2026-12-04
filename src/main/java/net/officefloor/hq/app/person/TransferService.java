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
 * then by the order they were added); a figure a statement bound is lost, no statement goes with
 * them, and references are not carried. The person leaves this sheet entirely: their patron links
 * (either way), pool memberships, statements, holds and watches are dropped.
 */
@Service
public class TransferService {

    private static final Pattern SHEET_ID = Pattern.compile("[A-Za-z0-9._-]{1,100}");

    private final PersonRepository people;
    private final ClaimRepository claims;
    private final ClaimLogRepository logs;
    private final ClaimCommentRepository comments;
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
            ClaimCommentRepository comments, ClaimService claimService, RetiredNumberRepository retiredNumbers,
            PatronageRepository patronages, PoolMemberRepository members, StatementRepository statements,
            WatchRepository watches, SheetService sheets, SheetRepository sheetRows, SettingsService settings,
            RollupService rollup, Audit audit) {
        this.people = people;
        this.claims = claims;
        this.logs = logs;
        this.comments = comments;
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
     * retired person, or a name, alias or contact already on the other sheet; (404) when the person is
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
        for (String key : from.nameKeys()) {
            if (!people.findGoingBy(target, key).isEmpty()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "A name or alias of the person is already on the other sheet");
            }
        }
        if (from.getContact() != null && people.existsBySheetIdAndContact(target, from.getContact())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The person's contact is already on the other sheet");
        }

        RollupService.Snapshot sourceBefore = rollup.snapshot(sheetId);
        RollupService.Snapshot targetBefore = rollup.snapshot(target);

        // The person arrives on the other sheet.
        Person arrived = people.saveAndFlush(from.copyTo(target, people.nextListPosition(target)));

        // Their claims, in the order they are listed (oldest first), each listed anew on the other sheet.
        List<Claim> theirs = new ArrayList<>(claims.lockBySheetIdAndPersonId(sheetId, from.getId()));
        theirs.sort(Comparator.comparing(Claim::getListOrder, Comparator.nullsFirst(Comparator.naturalOrder()))
                .thenComparing(Claim::getId));
        Map<Long, Claim> copies = new HashMap<>();
        Map<Long, List<ClaimLogEntry>> logsOf = new HashMap<>();
        for (Claim c : theirs) {
            Claim copy = claims.save(c.transferredTo(target, arrived.getId(), claims.nextListOrder()));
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
        }
        logs.flush();
        comments.flush();

        // The person leaves this sheet entirely.
        for (Claim c : theirs) {
            logs.deleteAll(logsOf.get(c.getId()));
            comments.deleteAll(comments.findBySheetIdAndClaimIdOrderByIdAsc(sheetId, c.getId()));
        }
        logs.flush();
        comments.flush();
        claims.deleteAll(theirs);
        claims.flush();
        patronages.deleteAll(patronages.findByPersonIdOrderByIdAsc(from.getId()));
        patronages.deleteAll(patronages.findByPatronIdOrderByIdAsc(from.getId()));
        patronages.flush();
        members.deleteAll(members.findByPersonIdOrderByIdAsc(from.getId()));
        members.flush();
        statements.deleteAll(statements.findBySheetIdAndPersonIdOrderByIdAsc(sheetId, from.getId()));
        statements.flush();
        watches.deleteAll(watches.findByPersonIdOrderByIdAsc(from.getId()));
        watches.flush();
        String name = from.getName();
        people.delete(from);
        people.flush();

        audit.change("PERSON_TRANSFERRED", sheetId, user, "name=" + name, "to=" + target);
        rollup.audit(sheetId, user, sourceBefore);
        audit.change("PERSON_TRANSFERRED", target, user, "name=" + arrived.getName(), "from=" + sheetId);
        rollup.audit(target, user, targetBefore);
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
