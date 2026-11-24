package net.officefloor.hq.app.claim;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.holiday.HolidayService;
import net.officefloor.hq.app.period.Period;
import net.officefloor.hq.app.period.PeriodService;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.rate.Rate;
import net.officefloor.hq.app.rate.RateService;
import net.officefloor.hq.app.role.Permission;
import net.officefloor.hq.app.role.Role;
import net.officefloor.hq.app.role.RoleService;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetService;
import net.officefloor.hq.app.voidreason.VoidReasonService;
import net.officefloor.hq.app.watch.WatchService;
import net.officefloor.hq.app.sheet.TodayChanged;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** The claims people make on each sheet. */
@Service
public class ClaimService {

    private final ClaimRepository claims;
    private final PersonRepository people;
    private final RateService rates;
    private final SheetService sheets;
    private final Audit audit;
    private final RollupService rollup;
    private final PeriodService periods;
    private final RoleService roles;
    private final ClaimLogRepository log;
    private final WatchService watches;
    private final HolidayService holidays;
    private final SheetTagService sheetTags;
    private final VoidReasonService voidReasons;
    private final ClaimCommentRepository comments;
    private final ClaimLineRepository lines;
    private final net.officefloor.hq.app.history.HistoryService history;
    private final net.officefloor.hq.app.rate.RateChain rateChain;

    public ClaimService(ClaimRepository claims, PersonRepository people, RateService rates, SheetService sheets,
            Audit audit, RollupService rollup, PeriodService periods, RoleService roles, ClaimLogRepository log,
            WatchService watches, HolidayService holidays, SheetTagService sheetTags, VoidReasonService voidReasons,
            ClaimCommentRepository comments, ClaimLineRepository lines,
            net.officefloor.hq.app.history.HistoryService history, net.officefloor.hq.app.rate.RateChain rateChain) {
        this.history = history;
        this.rateChain = rateChain;
        this.lines = lines;
        this.comments = comments;
        this.voidReasons = voidReasons;
        this.sheetTags = sheetTags;
        this.holidays = holidays;
        this.watches = watches;
        this.log = log;
        this.roles = roles;
        this.periods = periods;
        this.rollup = rollup;
        this.claims = claims;
        this.people = people;
        this.rates = rates;
        this.sheets = sheets;
        this.audit = audit;
    }

    /** The sheet's claims, newest first. */
    @Transactional(readOnly = true)
    public List<Claim> list(String sheetId) {
        return claims.findBySheetIdOrderByListSeqDescIdDesc(sheetId);
    }

    /** The sheet's claims' status logs, by claim id, each oldest first. */
    @Transactional(readOnly = true)
    public Map<Long, List<ClaimLogEntry>> logs(String sheetId) {
        Map<Long, List<ClaimLogEntry>> byClaim = new HashMap<>();
        for (ClaimLogEntry e : log.findBySheetIdOrderByIdAsc(sheetId)) {
            byClaim.computeIfAbsent(e.getClaimId(), k -> new ArrayList<>()).add(e);
        }
        return byClaim;
    }

    /** The sheet's claims' comments, by claim id, each oldest first. */
    @Transactional(readOnly = true)
    public Map<Long, List<ClaimComment>> comments(String sheetId) {
        Map<Long, List<ClaimComment>> byClaim = new HashMap<>();
        for (ClaimComment c : comments.findBySheetIdOrderByIdAsc(sheetId)) {
            byClaim.computeIfAbsent(c.getClaimId(), k -> new ArrayList<>()).add(c);
        }
        return byClaim;
    }

    /** A claim's comments, oldest first. */
    @Transactional(readOnly = true)
    public List<ClaimComment> commentsOf(String sheetId, long claimId) {
        return comments.findBySheetIdAndClaimIdOrderByIdAsc(sheetId, claimId);
    }

    /**
     * Comment on a claim, in any status: the comment is kept with the user and the sheet's today and
     * written as COMMENT_ADDED with its text (before any for=). A blank comment is refused, as is any change
     * by a viewer or on an archived sheet.
     */
    @Transactional
    public Claim addComment(String sheetId, String user, long id, String text) {
        Sheet sheet = sheets.lock(sheetId, user);
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
        String comment = text == null ? "" : text.trim();
        if (comment.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A comment cannot be empty");
        }
        Person person = person(sheetId, claim.getPersonId());
        comments.save(new ClaimComment(sheetId, claim.getId(), comment, user, sheet.getToday()));
        audit.recordOnCommit(auditLine("COMMENT_ADDED", sheetId, user, person, claim, claim.getNumber())
                + " text=" + comment);
        return claim;
    }

    /** The sheet's claims' lines, by claim id, each in the order added. */
    @Transactional(readOnly = true)
    public Map<Long, List<ClaimLine>> lines(String sheetId) {
        Map<Long, List<ClaimLine>> byClaim = new HashMap<>();
        for (ClaimLine l : lines.findBySheetIdOrderByIdAsc(sheetId)) {
            byClaim.computeIfAbsent(l.getClaimId(), k -> new ArrayList<>()).add(l);
        }
        return byClaim;
    }

    /** A claim's lines, in the order added. */
    @Transactional(readOnly = true)
    public List<ClaimLine> linesOf(String sheetId, long claimId) {
        return lines.findBySheetIdAndClaimIdOrderByIdAsc(sheetId, claimId);
    }

    /**
     * Add a line to a DRAFT claim: a label (trimmed, not blank), a whole quantity of at least 1 and a
     * unit amount of no more than two decimals, not negative. The claim's amount becomes its lines'
     * quantities times their unit amounts, added up. It counts as editing the claim (the user becomes
     * the one who last edited it). Written as CLAIM_LINE_ADDED with the new amount, followed by
     * label, qty and unit. Refused (409) for a claim that is not a DRAFT or whose due-by is in a
     * closed period, (423) for one another user's editor locks, and as any change by a viewer or on
     * an archived sheet.
     */
    @Transactional
    public Claim addLine(String sheetId, String user, long id, String label, String qty, String unit) {
        sheets.lock(sheetId, user);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
        if (claim.getStatus() != ClaimStatus.DRAFT) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only a draft claim can have lines added");
        }
        periods.requireOpen(sheetId, claim.getDueBy());
        requireNotLockedByOther(claim, user);
        String name = label == null ? "" : label.trim();
        if (name.isEmpty() || name.length() > 200) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A line needs a label");
        }
        int quantity;
        try {
            quantity = Integer.parseInt(qty == null ? "" : qty.trim());
        } catch (NumberFormatException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A line's quantity is a whole number");
        }
        if (quantity < 1) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A line's quantity is at least 1");
        }
        BigDecimal each;
        try {
            each = new BigDecimal(unit == null ? "" : unit.trim());
        } catch (NumberFormatException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A line's unit amount is a number");
        }
        if (each.signum() < 0 || each.stripTrailingZeros().scale() > 2 || each.precision() - each.scale() > 12) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "A line's unit amount has no more than two decimals and is not negative");
        }
        each = each.setScale(2, RoundingMode.UNNECESSARY);
        ClaimLine line = lines.saveAndFlush(new ClaimLine(sheetId, claim.getId(), name, quantity, each));
        claim.setAmount(linesTotal(sheetId, claim.getId()));
        claim.setEditedBy(user);
        Claim saved = claims.saveAndFlush(claim);
        Person person = person(sheetId, saved.getPersonId());
        audit.recordOnCommit(auditLine("CLAIM_LINE_ADDED", sheetId, user, person, saved, saved.getNumber())
                + " label=" + line.getLabel() + " qty=" + line.getQty() + " unit=" + line.getUnit().toPlainString());
        rollup.recordChanges(sheetId, user, before);
        return saved;
    }

    /** The total of a claim's lines (two decimals), or null when it has none. */
    private BigDecimal linesTotal(String sheetId, long claimId) {
        List<ClaimLine> own = lines.findBySheetIdAndClaimIdOrderByIdAsc(sheetId, claimId);
        if (own.isEmpty()) {
            return null;
        }
        return own.stream().map(ClaimLine::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2, RoundingMode.UNNECESSARY);
    }

    /** The sheet's today (null for a sheet never loaded). */
    @Transactional(readOnly = true)
    public LocalDate today(String sheetId) {
        return sheets.today(sheetId);
    }

    /** A claim's status log, oldest first. */
    @Transactional(readOnly = true)
    public List<ClaimLogEntry> logOf(String sheetId, long claimId) {
        return log.findBySheetIdAndClaimIdOrderByIdAsc(sheetId, claimId);
    }

    /** Add a claim for a person; a missing date takes the sheet's entry date, else its today. */
    @Transactional
    public Claim add(String sheetId, String user, long personId, BigDecimal amount, LocalDate date, String note) {
        return add(sheetId, user, personId, amount, date, note, null, null);
    }

    /** Add a claim for a person, with no external reference. */
    @Transactional
    public Claim add(String sheetId, String user, long personId, BigDecimal amount, LocalDate date, String note,
            String corrects) {
        return add(sheetId, user, personId, amount, date, note, corrects, null);
    }

    /** Add a claim for a person; a missing date takes the sheet's entry date, else its today. A negative amount is a
     *  correction, allowed only when {@code corrects} names a settled claim of the same person. A
     *  {@code ref} (trimmed; blank is none) already used on the sheet, without regard to case, is refused. */
    @Transactional
    public Claim add(String sheetId, String user, long personId, BigDecimal amount, LocalDate date, String note,
            String corrects, String ref) {
        return add(sheetId, user, personId, amount, date, note, corrects, ref, null);
    }

    /** Add a claim for a person, as above, carrying {@code tags} (comma separated; see {@link #tagsOf}). */
    @Transactional
    public Claim add(String sheetId, String user, long personId, BigDecimal amount, LocalDate date, String note,
            String corrects, String ref, String tags) {
        // Take turns with closing a period, so a claim cannot slip into one as it closes.
        Sheet sheet = sheets.lock(sheetId, user);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Person person = person(sheetId, personId);
        // A missing date takes the sheet's entry date while it is set, else the sheet's today.
        LocalDate day = date != null ? date : sheet.entryDateOrToday();
        requireNotRetired(person, day);
        // The due-by is fixed now, from the person's own terms, else the terms of the grade they have,
        // else the sheet's, each in force on the day the claim is created (the sheet's today); counted in
        // business days past the weekends and the sheet's holidays as they stand now; the claim belongs to
        // the period its due-by falls in.
        LocalDate created = sheet.getToday() != null ? sheet.getToday() : day;
        int terms = sheet.termsFor(created, person.gradeOn(created), person.termsOn(created));
        LocalDate dueBy = holidays.dueBy(sheetId, day, terms);
        periods.requireOpen(sheetId, dueBy);
        requireValidCorrection(sheetId, personId, amount, corrects, null);
        String reference = refOf(ref);
        if (reference != null && claims.existsBySheetIdAndRefIgnoreCase(sheetId, reference)) {
            throw refUsed();
        }
        Claim claim = new Claim(sheetId, personId, amount, day, noteOf(note));
        claim.setCorrects(corrects);
        claim.setRef(reference);
        claim.setTags(tagsOf(tags));
        claim.setDueBy(dueBy);
        claim.setTerms(terms);
        claim.setListSeq(claims.nextListSeq());
        // A claim added into a soft-closed period (by its due-by) is a late entry.
        claim.setLateEntry(periods.periodOf(sheetId, dueBy).map(Period::isSoftClosed).orElse(false));
        Claim saved = claims.saveAndFlush(claim);
        logStatus(sheet, user, saved, person);
        audit.recordOnCommit(auditLine("CLAIM_ADDED", sheetId, user, person, saved, saved.getNumber())
                + (saved.getRef() != null ? " ref=" + saved.getRef() : "")
                + (saved.getTags() != null ? " tags=" + saved.getTags() : ""));
        recordTags(sheetId, saved.getTags());
        if (saved.isLateEntry()) {
            audit("LATE_ENTRY", sheetId, user, person, saved);
        }
        rollup.recordChanges(sheetId, user, before);
        return saved;
    }

    /** Change a claim's amount, date and note; a missing date takes the sheet's today. */
    @Transactional
    public Claim update(String sheetId, String user, long id, BigDecimal amount, LocalDate date, String note,
            String corrects, String ref, String tags) {
        sheets.lock(sheetId, user);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
        if (claim.getStatus() != ClaimStatus.DRAFT) {
            // Only a draft can be edited; to change an open claim, void it and add a new one.
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only a draft claim can be edited");
        }
        requireNotLockedByOther(claim, user);
        LocalDate day = dateOrToday(sheetId, date);
        // The claim's period is its due-by's, which an edit leaves as it is: it may not be closed.
        periods.requireOpen(sheetId, claim.getDueBy());
        requireNotRetired(person(sheetId, claim.getPersonId()), day);
        requireValidCorrection(sheetId, claim.getPersonId(), amount, corrects, claim.getId());
        BigDecimal fromLines = linesTotal(sheetId, claim.getId());
        if (fromLines != null && (amount == null || amount.compareTo(fromLines) != 0)) {
            // A claim with lines has its lines' total as its amount: another amount is refused.
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A claim with lines has its lines' total as its amount");
        }
        String reference = refOf(ref);
        if (reference != null && claims.existsBySheetIdAndRefIgnoreCaseAndIdNot(sheetId, reference, claim.getId())) {
            throw refUsed();
        }
        claim.setRef(reference);
        claim.setTags(tagsOf(tags));
        claim.setAmount(amount);
        claim.setCorrects(corrects);
        claim.setDate(day);
        claim.setNote(noteOf(note));
        claim.setEditedBy(user);
        // Saving the editor releases the claim.
        claim.setLockedBy(null);
        Claim saved = claims.saveAndFlush(claim);
        recordTags(sheetId, saved.getTags());
        audit("CLAIM_EDITED", sheetId, user, person(sheetId, saved.getPersonId()), saved);
        rollup.recordChanges(sheetId, user, before);
        return saved;
    }

    /**
     * Open a claim's editor: lock the claim for {@code user} until the editor is saved or cancelled,
     * or the sheet's today changes. Refused (409) for a claim that cannot be edited (not a DRAFT, or
     * with its due-by in a closed period) or one another user's editor locks; a viewer is refused (403) as for
     * any change. A refusal takes no lock. Any other claim of the same person the user had locked is
     * released, as the person has one editor. Nothing is audited.
     */
    @Transactional
    public Claim lock(String sheetId, String user, long id) {
        sheets.lock(sheetId, user);
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
        if (claim.getStatus() != ClaimStatus.DRAFT) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only a draft claim can be edited");
        }
        periods.requireOpen(sheetId, claim.getDueBy());
        requireNotLockedByOther(claim, user);
        for (Claim other : claims.findBySheetIdAndLockedByIsNotNull(sheetId)) {
            if (!other.getId().equals(claim.getId()) && other.getPersonId().equals(claim.getPersonId())
                    && user.equals(other.getLockedBy())) {
                other.setLockedBy(null);
            }
        }
        claim.setLockedBy(user);
        return claims.saveAndFlush(claim);
    }

    /** Cancel a claim's editor: release the claim if {@code user} holds its lock; otherwise nothing
     *  changes (and nothing is refused). */
    @Transactional
    public Claim unlock(String sheetId, String user, long id) {
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
        if (!user.equals(claim.getLockedBy())) {
            return claim;
        }
        sheets.lock(sheetId, user);
        claim.setLockedBy(null);
        return claims.saveAndFlush(claim);
    }

    /** A change of the sheet's today releases every claim lock on it. */
    @EventListener
    public void onTodayChanged(TodayChanged changed) {
        for (Claim claim : claims.findBySheetIdAndLockedByIsNotNull(changed.sheetId())) {
            claim.setLockedBy(null);
        }
    }

    /** Refuses a change to a claim another user's open editor locks. */
    private static void requireNotLockedByOther(Claim claim, String user) {
        if (claim.getLockedBy() != null && !claim.getLockedBy().equals(user)) {
            throw new ResponseStatusException(HttpStatus.LOCKED, "Another user is editing this claim");
        }
    }

    /** Move a claim to a new status, if its current status allows it. */
    @Transactional
    public Claim changeStatus(String sheetId, String user, long id, ClaimStatus status) {
        return changeStatus(sheetId, user, id, status, null);
    }

    /** Move a claim to a new status, if its current status allows it; a void is given a reason
     *  from the sheet's list of void reasons, which it needs while that list is not empty. */
    @Transactional
    public Claim changeStatus(String sheetId, String user, long id, ClaimStatus status, String voidReason) {
        return changeStatus(sheetId, user, id, status, voidReason, false, null);
    }

    /** Move a claim to a new status; a settle may be taken as of a date ({@code settleOn}, null for
     *  now) on or before the sheet's today: its due is frozen as it stood at the end of that day (see
     *  {@link #dueAsOf}). A date after today, or a claim not yet made then, is refused. */
    @Transactional
    public Claim changeStatus(String sheetId, String user, long id, ClaimStatus status, String voidReason,
            LocalDate settleOn) {
        return changeStatus(sheetId, user, id, status, voidReason, false, status == ClaimStatus.SETTLED ? settleOn : null);
    }

    /** Move a claim to a new status; when {@code judgedElsewhere}, the four-eyes rules and the
     *  proof rule have already been judged on another claim (a part-settle's original). */
    private Claim changeStatus(String sheetId, String user, long id, ClaimStatus status, String voidReason,
            boolean judgedElsewhere) {
        return changeStatus(sheetId, user, id, status, voidReason, judgedElsewhere, null);
    }

    private Claim changeStatus(String sheetId, String user, long id, ClaimStatus status, String voidReason,
            boolean judgedElsewhere, LocalDate settleOn) {
        // Status changes on a sheet take turns, so the claim is read as the last change left it and
        // two users opening the same draft at once cannot both give it a number.
        sheets.lock(sheetId, user);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
        Permission action = switch (status) {
            case OPEN -> Permission.OPEN;
            case SETTLED -> Permission.SETTLE;
            case VOID -> Permission.VOID;
            default -> null;
        };
        if (action != null) {
            // The permission matrix decides which roles may open, settle or void a claim.
            roles.requireAllowed(sheetId, user, action, "Your role may not " + action.code() + " a claim");
        }
        periods.requireOpen(sheetId, claim.getDueBy());
        boolean voidingSettled = status == ClaimStatus.VOID && claim.getStatus() == ClaimStatus.SETTLED;
        String reversed = null;
        if (voidingSettled) {
            requireVoidableSettled(sheetId, user, claim);
            reversed = dueText(claim);
        } else if (!claim.getStatus().canMoveTo(status)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "A " + claim.getStatus() + " claim cannot become " + status);
        }
        if (status == ClaimStatus.SETTLED && claim.isDeferredOn(sheets.today(sheetId))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A deferred claim cannot be settled until its date");
        }
        if (status == ClaimStatus.SETTLED && !judgedElsewhere && user.equals(claim.getOpenedBy())) {
            // Four eyes: whoever opened a claim cannot also settle it.
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The user who opened a claim cannot settle it");
        }
        if (status == ClaimStatus.SETTLED && !judgedElsewhere && user.equals(claim.getEditedBy())) {
            // Four eyes: whoever last edited a claim cannot also settle it.
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The user who last edited a claim cannot settle it");
        }
        if (status == ClaimStatus.OPEN) {
            requireFlagAllows(sheetId, user, claim);
            requireUnderPeriodCap(sheetId, claim);
            requireUnderMaxOpen(sheetId, user, claim);
            requireNoteIfAboveThreshold(sheetId, user, claim);
            claim.setOpenedBy(user);
            if (aboveReviewThreshold(sheetId, user, claim)) {
                // Above the review threshold the claim waits for a steward's review.
                status = ClaimStatus.REVIEW;
            }
            // An opened claim has no number yet: it receives one when it is settled.
        }
        String reason = null;
        if (status == ClaimStatus.VOID) {
            reason = voidReasons.requireForVoid(sheetId, voidReason);
            claim.setVoidReason(reason);
        }
        // Voiding keeps the claim's number (never given out again) and who opened it.
        Person person = person(sheetId, claim.getPersonId());
        if (status == ClaimStatus.SETTLED) {
            BigDecimal due = settleOn == null ? settlingDue(sheetId, user, claim, person)
                    : dueAsOf(sheetId, claim, settleOn);
            if (!judgedElsewhere) {
                requireProofIfAboveThreshold(sheetId, user, claim, person, due);
            }
            if (aboveClerkLimit(sheetId, user, person, claim, due)) {
                // A clerk settling above the limit sends the claim to a steward for approval; it
                // stays open (and unfrozen) until then.
                status = ClaimStatus.PENDING;
            } else {
                claim.setSettledDue(due);
                // The claim receives its number now, at settlement (one already numbered keeps it).
                numberIfNone(sheetId, user, claim);
            }
        }
        if (status == ClaimStatus.SETTLED || status == ClaimStatus.PENDING) {
            // Settled one at a time: no batch (a bulk settle gives it its batch afterwards).
            claim.setSettleBatch(null);
        }
        claim.setStatus(status);
        Claim saved = claims.saveAndFlush(claim);
        logStatus(sheets.lock(sheetId, user), user, saved, person);
        String event = switch (status) {
            case OPEN -> "CLAIM_OPENED";
            case PENDING -> "CLAIM_PENDING";
            case SETTLED -> "CLAIM_SETTLED";
            case VOID -> "CLAIM_VOIDED";
            case REVIEW -> "CLAIM_REVIEW";
            case DRAFT, DELETED -> throw new IllegalStateException();
        };
        String line = auditLine(event, sheetId, user, person, saved, saved.getNumber());
        if (status == ClaimStatus.SETTLED) {
            line += " due=" + dueText(saved);
        }
        if (voidingSettled) {
            line += " reversed=" + reversed;
        }
        if (status == ClaimStatus.SETTLED && settleOn != null) {
            line += " on=" + settleOn;
        }
        if (reason != null) {
            line += " reason=" + reason;
        }
        audit.recordOnCommit(line);
        if (status == ClaimStatus.SETTLED) {
            watches.notifyWatchers(sheetId, user, person, saved.getNumber());
        }
        rollup.recordChanges(sheetId, user, before);
        return saved;
    }

    /**
     * Delete a DRAFT claim: it becomes DELETED, counts nowhere and cannot be edited, opened or voided.
     * Its log gains a DELETED line and CLAIM_DELETED is written. Any other status, a claim in a closed
     * period (by its due-by), or one another user's editor locks, is refused.
     */
    @Transactional
    public Claim delete(String sheetId, String user, long id) {
        Sheet sheet = sheets.lock(sheetId, user);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
        if (claim.getStatus() != ClaimStatus.DRAFT) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only a DRAFT claim can be deleted");
        }
        periods.requireOpen(sheetId, claim.getDueBy());
        requireNotLockedByOther(claim, user);
        Person person = person(sheetId, claim.getPersonId());
        claim.setLockedBy(null);
        claim.setStatus(ClaimStatus.DELETED);
        Claim saved = claims.saveAndFlush(claim);
        logStatus(sheet, user, saved, person);
        audit("CLAIM_DELETED", sheetId, user, person, saved);
        rollup.recordChanges(sheetId, user, before);
        return saved;
    }

    /**
     * Restore a DELETED claim to DRAFT, on the same sheet-today it was deleted (by its log's latest
     * DELETED line); on a later day, or for a claim in any other status or in a closed period, it is
     * refused. Its log gains a DRAFT line and CLAIM_RESTORED is written.
     */
    @Transactional
    public Claim restore(String sheetId, String user, long id) {
        Sheet sheet = sheets.lock(sheetId, user);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
        if (claim.getStatus() != ClaimStatus.DELETED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only a DELETED claim can be restored");
        }
        LocalDate deletedOn = log.findBySheetIdAndClaimIdOrderByIdAsc(sheetId, claim.getId()).stream()
                .filter(e -> e.getStatus() == ClaimStatus.DELETED)
                .map(ClaimLogEntry::getChangedOn)
                .reduce((first, second) -> second)
                .orElse(null);
        if (deletedOn == null || !deletedOn.equals(sheet.getToday())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "A deleted claim can be restored only on the day it was deleted");
        }
        periods.requireOpen(sheetId, claim.getDueBy());
        Person person = person(sheetId, claim.getPersonId());
        claim.setStatus(ClaimStatus.DRAFT);
        Claim saved = claims.saveAndFlush(claim);
        logStatus(sheet, user, saved, person);
        audit("CLAIM_RESTORED", sheetId, user, person, saved);
        rollup.recordChanges(sheetId, user, before);
        return saved;
    }

    /** Settles a claim as its Settle button would (to SETTLED, or PENDING for a clerk above the
     *  limit), as part of a bulk-settle batch: {@code batch} is the batch's number, or null when this
     *  is the batch's first claim to settle, which gives out the sheet's next batch number. Refused
     *  exactly as the Settle button is, leaving the claim and the sheet's batch numbers as they were. */
    @Transactional
    public Claim settleInBatch(String sheetId, String user, long id, Long batch) {
        Claim claim = changeStatus(sheetId, user, id, ClaimStatus.SETTLED, null);
        long number = batch != null ? batch : sheets.lock(sheetId, user).nextSettleBatch();
        claim.setSettleBatch(number);
        return claims.saveAndFlush(claim);
    }

    /** How many days after its settlement (by the sheet's today) a steward may still void a
     *  SETTLED claim. */
    static final int VOID_SETTLED_DAYS = 7;

    /** A SETTLED claim may be voided only by a steward, and only within {@link #VOID_SETTLED_DAYS}
     *  days of its settlement: the date of its status log's latest SETTLED line. Its period must be
     *  open (checked by the caller). Voiding keeps its number and its frozen figure, which leaves
     *  every total. */
    private void requireVoidableSettled(String sheetId, String user, Claim claim) {
        if (roles.roleOf(sheetId, user) != Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only a steward can void a SETTLED claim");
        }
        LocalDate settledOn = log.findBySheetIdAndClaimIdOrderByIdAsc(sheetId, claim.getId()).stream()
                .filter(e -> e.getStatus() == ClaimStatus.SETTLED)
                .map(ClaimLogEntry::getChangedOn)
                .reduce((first, second) -> second)
                .orElse(null);
        LocalDate today = sheets.today(sheetId);
        if (settledOn == null || today.isAfter(settledOn.plusDays(VOID_SETTLED_DAYS))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "A SETTLED claim can be voided only within " + VOID_SETTLED_DAYS + " days of its settlement");
        }
    }

    /** A steward approves a PENDING claim: it becomes SETTLED, its due frozen as it stands now (the figure
     *  a statement bound it to, if any). The
     *  user who opened the claim cannot approve it. */
    @Transactional
    public Claim approve(String sheetId, String user, long id) {
        sheets.lock(sheetId, user);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Claim claim = pending(sheetId, user, id);
        if (user.equals(claim.getOpenedBy())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The user who opened a claim cannot approve it");
        }
        if (user.equals(claim.getEditedBy())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The user who last edited a claim cannot approve it");
        }
        Person person = person(sheetId, claim.getPersonId());
        BigDecimal due = settlingDue(sheetId, user, claim, person);
        requireProofIfAboveThreshold(sheetId, user, claim, person, due);
        claim.setSettledDue(due);
        // The claim receives its number now, on approval (one already numbered keeps it).
        numberIfNone(sheetId, user, claim);
        claim.setStatus(ClaimStatus.SETTLED);
        Claim saved = claims.saveAndFlush(claim);
        logStatus(sheets.lock(sheetId, user), user, saved, person);
        audit.recordOnCommit(auditLine("CLAIM_APPROVED", sheetId, user, person, saved, saved.getNumber())
                + " due=" + dueText(saved));
        watches.notifyWatchers(sheetId, user, person, saved.getNumber());
        rollup.recordChanges(sheetId, user, before);
        return saved;
    }

    /**
     * A steward reviews a claim in REVIEW: it becomes OPEN, still unnumbered (it is numbered when
     * settled). CLAIM_REVIEWED is written, then CLAIM_OPENED. Whoever opened it stays its opener. Anyone but a
     * steward, a claim in any other status, or one in a closed period, is refused.
     */
    @Transactional
    public Claim review(String sheetId, String user, long id) {
        Sheet sheet = sheets.lock(sheetId, user);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
        if (roles.roleOf(sheetId, user) != Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only a steward can review a claim");
        }
        if (claim.getStatus() != ClaimStatus.REVIEW) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only a claim in REVIEW can be reviewed");
        }
        periods.requireOpen(sheetId, claim.getDueBy());
        requireUnderPeriodCap(sheetId, claim);
        Person person = person(sheetId, claim.getPersonId());
        claim.setStatus(ClaimStatus.OPEN);
        Claim saved = claims.saveAndFlush(claim);
        logStatus(sheet, user, saved, person);
        audit("CLAIM_REVIEWED", sheetId, user, person, saved, null);
        audit("CLAIM_OPENED", sheetId, user, person, saved);
        rollup.recordChanges(sheetId, user, before);
        return saved;
    }

    /**
     * A steward assigns a claim in REVIEW to a user (trimmed): the claim shows them as its reviewer.
     * REVIEW_ASSIGNED is written, ending with {@code user=<the assignee>}. A blank user, a claim in
     * any other status, or anyone but a steward, is refused.
     */
    @Transactional
    public Claim assignReview(String sheetId, String user, long id, String assignee) {
        sheets.lock(sheetId, user);
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
        if (roles.roleOf(sheetId, user) != Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only a steward can assign a review");
        }
        if (assignee == null || assignee.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Name the user to assign the review to");
        }
        if (claim.getStatus() != ClaimStatus.REVIEW) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only a claim in REVIEW can be assigned");
        }
        Person person = person(sheetId, claim.getPersonId());
        claim.setReviewAssignee(assignee.trim());
        Claim saved = claims.saveAndFlush(claim);
        audit.recordOnCommit(auditLine("REVIEW_ASSIGNED", sheetId, user, person, saved, saved.getNumber())
                + " user=" + saved.getReviewAssignee());
        return saved;
    }

    /** Whether a claim being opened has a due (as the screen shows it) above the review threshold in
     *  force on its date (a due of n/a is above no threshold). */
    private boolean aboveReviewThreshold(String sheetId, String user, Claim claim) {
        Sheet sheet = sheets.lock(sheetId, user);
        BigDecimal threshold = sheet.reviewThresholdOn(claim.getDate());
        if (threshold == null) {
            return false;
        }
        BigDecimal due = shownDue(sheet, claim, person(sheetId, claim.getPersonId()));
        return due != null && due.compareTo(threshold) > 0;
    }

    /** A steward rejects a PENDING claim with a reason: it is OPEN again, still bound by its
     *  person's last statement if that statement included it. */
    @Transactional
    public Claim reject(String sheetId, String user, long id, String reason) {
        sheets.lock(sheetId, user);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Claim claim = pending(sheetId, user, id);
        Person person = person(sheetId, claim.getPersonId());
        claim.setStatus(ClaimStatus.OPEN);
        Claim saved = claims.saveAndFlush(claim);
        logStatus(sheets.lock(sheetId, user), user, saved, person);
        audit.recordOnCommit(auditLine("CLAIM_REJECTED", sheetId, user, person, saved, saved.getNumber())
                + " reason=" + reason);
        rollup.recordChanges(sheetId, user, before);
        return saved;
    }

    /**
     * A user whose role may reassign (by default a steward) moves a DRAFT, OPEN or PENDING claim to another person on the sheet. The claim keeps
     * its date but takes the next number in the sequence it would be numbered in (a draft has none
     * and gets none; its old number is never used again), loses any figure a statement bound it to (it is live again until its new
     * person's next statement) and is listed as its new person's newest claim. A settled or voided
     * claim cannot move, nor can a correction (it corrects a claim of its own person), nor a claim
     * in a closed period, nor one dated after the new person's retirement date.
     */
    @Transactional
    public Claim reassign(String sheetId, String user, long id, long toPersonId) {
        return reassign(sheetId, user, id, toPersonId, false);
    }

    /** As {@link #reassign(String, String, long, long)}; {@code allowSame} lets a claim be moved to the
     *  person it is already on (a bulk move to that person re-lists it as their newest claim). */
    @Transactional
    public Claim reassign(String sheetId, String user, long id, long toPersonId, boolean allowSame) {
        sheets.lock(sheetId, user);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
        roles.requireAllowed(sheetId, user, Permission.REASSIGN, "Your role may not reassign a claim");
        ClaimStatus status = claim.getStatus();
        if (status != ClaimStatus.DRAFT && status != ClaimStatus.OPEN && status != ClaimStatus.PENDING) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A " + status + " claim cannot be reassigned");
        }
        if (claim.getCorrects() != null || claim.isCorrection()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A correction cannot be reassigned");
        }
        if (!allowSame && claim.getPersonId() == toPersonId) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The claim is already that person's");
        }
        Person from = person(sheetId, claim.getPersonId());
        Person to = person(sheetId, toPersonId);
        periods.requireOpen(sheetId, claim.getDueBy());
        requireNotRetired(to, claim.getDate());
        claim.unbind();
        claim.moveTo(to.getId(), claims.nextListSeq());
        renumber(sheetId, user, claim);
        Claim saved = claims.saveAndFlush(claim);
        audit.recordOnCommit(auditLine("CLAIM_REASSIGNED", sheetId, user, to, saved, saved.getNumber())
                + " from=" + from.getName() + " to=" + to.getName());
        rollup.recordChanges(sheetId, user, before);
        return saved;
    }

    /**
     * A steward re-settles a SETTLED claim in an open period: its due is frozen again at the figure
     * it would have today as an open claim bound by no statement (today's rates, grades, floor and
     * late charge). The status log gains a SETTLED line for it.
     */
    @Transactional
    public Claim resettle(String sheetId, String user, long id) {
        Sheet sheet = sheets.lock(sheetId, user);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
        if (roles.roleOf(sheetId, user) != Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only a steward can re-settle a claim");
        }
        if (claim.getStatus() != ClaimStatus.SETTLED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only a SETTLED claim can be re-settled");
        }
        periods.requireOpen(sheetId, claim.getDueBy());
        Person person = person(sheetId, claim.getPersonId());
        String old = dueText(claim);
        BigDecimal figure = liveFigure(sheet, claim, person);
        BigDecimal base = sheet.floored(claim, figure);
        claim.setSettledDue(base == null ? null : base.add(sheet.lateChargeAsOpen(claim, person.gradeOn(claim.getDate()), base)));
        Claim saved = claims.saveAndFlush(claim);
        logStatus(sheet, user, saved, person);
        audit.recordOnCommit(auditLine("CLAIM_RESETTLED", sheetId, user, person, saved, saved.getNumber())
                + " old=" + old + " new=" + dueText(saved));
        watches.notifyWatchers(sheetId, user, person, saved.getNumber());
        rollup.recordChanges(sheetId, user, before);
        return saved;
    }

    /**
     * Defer an OPEN claim to a date after the sheet's today: until the sheet's today reaches it, the
     * claim counts in no total, is not overdue, cannot be settled and is left unbound by a
     * statement. A claim that is not OPEN, a date not after today, or a claim in a closed period is
     * refused.
     */
    @Transactional
    public Claim defer(String sheetId, String user, long id, LocalDate until) {
        Sheet sheet = sheets.lock(sheetId, user);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
        if (claim.getStatus() != ClaimStatus.OPEN) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only an OPEN claim can be deferred");
        }
        if (until == null || !until.isAfter(sheet.getToday())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A claim can only be deferred to a date after today");
        }
        periods.requireOpen(sheetId, claim.getDueBy());
        Person person = person(sheetId, claim.getPersonId());
        claim.setDeferredUntil(until);
        Claim saved = claims.saveAndFlush(claim);
        audit.recordOnCommit(auditLine("CLAIM_DEFERRED", sheetId, user, person, saved, saved.getNumber())
                + " until=" + until);
        rollup.recordChanges(sheetId, user, before);
        return saved;
    }

    /**
     * Share a claim with another person on the sheet: they hold {@code share} percent (two decimals,
     * more than 0.00) of its due. The claim's own person, a person already holding a share, shares
     * totalling more than 100.00, and a SETTLED, VOID or DELETED claim are refused.
     */
    @Transactional
    public Claim share(String sheetId, String user, long id, long personId, BigDecimal share) {
        sheets.lock(sheetId, user);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
        if (claim.getStatus() == ClaimStatus.SETTLED || claim.getStatus() == ClaimStatus.VOID
                || claim.getStatus() == ClaimStatus.DELETED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A SETTLED, VOID or DELETED claim cannot be shared");
        }
        if (share == null || share.scale() > 2 || share.signum() <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A share must be more than 0.00, with two decimals");
        }
        Person holder = person(sheetId, personId);
        if (claim.getPersonId() == personId) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A claim cannot be shared with its own person");
        }
        BigDecimal total = share;
        for (Claim.Share s : claim.getShareList()) {
            if (s.personId() == personId) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "That person already holds a share of this claim");
            }
            total = total.add(s.share());
        }
        if (total.compareTo(new BigDecimal("100.00")) > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The shares would total more than 100.00");
        }
        Person person = person(sheetId, claim.getPersonId());
        claim.addShare(personId, share);
        Claim saved = claims.saveAndFlush(claim);
        audit.recordOnCommit(auditLine("CLAIM_SHARED", sheetId, user, person, saved, null)
                + " with=" + holder.getName() + " share=" + share.setScale(2).toPlainString());
        rollup.recordChanges(sheetId, user, before);
        return saved;
    }

    /**
     * A steward waives an OPEN or PENDING claim's late charge: from then on it bears none, whatever
     * its overdue state. Anyone else, any other status, or a claim already waived is refused.
     */
    @Transactional
    public Claim waive(String sheetId, String user, long id) {
        sheets.lock(sheetId, user);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
        if (roles.roleOf(sheetId, user) != Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only a steward can waive a claim's late charge");
        }
        if (claim.getStatus() != ClaimStatus.OPEN && claim.getStatus() != ClaimStatus.PENDING) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only an OPEN or PENDING claim's late charge can be waived");
        }
        if (claim.isWaived()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This claim's late charge is already waived");
        }
        Person person = person(sheetId, claim.getPersonId());
        claim.setWaived(true);
        Claim saved = claims.saveAndFlush(claim);
        audit.recordOnCommit(auditLine("CLAIM_WAIVED", sheetId, user, person, saved, saved.getNumber()));
        rollup.recordChanges(sheetId, user, before);
        return saved;
    }

    /**
     * Hold or release an OPEN or PENDING claim: a held claim leaves the live totals as a held
     * person's claims do (a figure bound by a statement stays in). Any other status is refused.
     */
    @Transactional
    public Claim toggleHold(String sheetId, String user, long id) {
        sheets.lock(sheetId, user);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
        if (claim.getStatus() != ClaimStatus.OPEN && claim.getStatus() != ClaimStatus.PENDING) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only an OPEN or PENDING claim can be held or released");
        }
        Person person = person(sheetId, claim.getPersonId());
        claim.setHeld(!claim.isHeld());
        Claim saved = claims.saveAndFlush(claim);
        audit.recordOnCommit(auditLine(saved.isHeld() ? "CLAIM_HELD" : "CLAIM_RELEASED", sheetId, user, person,
                saved, saved.getNumber()));
        rollup.recordChanges(sheetId, user, before);
        return saved;
    }

    /**
     * A steward re-dates an OPEN or PENDING claim. Its due-by stays as it was fixed and a figure a
     * statement bound it to stays bound; as a claim belongs to the period its due-by falls in, its
     * period and number stay too. A date after the person's retirement, or a claim whose due-by is
     * in a closed period, is refused.
     */
    @Transactional
    public Claim redate(String sheetId, String user, long id, LocalDate date) {
        Sheet sheet = sheets.lock(sheetId, user);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
        if (roles.roleOf(sheetId, user) != Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only a steward can re-date a claim");
        }
        if (claim.getStatus() != ClaimStatus.OPEN && claim.getStatus() != ClaimStatus.PENDING) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only an OPEN or PENDING claim can be re-dated");
        }
        if (date == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A new date is needed");
        }
        LocalDate old = claim.getDate();
        // The claim's period is its due-by's, which a re-date leaves as it is (so is its number).
        periods.requireOpen(sheetId, claim.getDueBy());
        Person person = person(sheetId, claim.getPersonId());
        requireNotRetired(person, date);
        claim.setDate(date);
        Claim saved = claims.saveAndFlush(claim);
        audit.recordOnCommit(auditLine("CLAIM_REDATED", sheetId, user, person, saved, saved.getNumber())
                + " old=" + old + " new=" + date);
        rollup.recordChanges(sheetId, user, before);
        return saved;
    }

    /**
     * A steward sets the due-by of a DRAFT, OPEN or PENDING claim directly. It stays as set (a
     * holiday added later does not move it); overdue, the late charge, grace and the claim's period
     * follow it. A due-by in, or moved out of, a closed period is refused.
     */
    @Transactional
    public Claim setDueBy(String sheetId, String user, long id, LocalDate dueBy) {
        sheets.lock(sheetId, user);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
        if (roles.roleOf(sheetId, user) != Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only a steward can set a claim's due-by");
        }
        if (claim.getStatus() != ClaimStatus.DRAFT && claim.getStatus() != ClaimStatus.OPEN
                && claim.getStatus() != ClaimStatus.PENDING) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Only a DRAFT, OPEN or PENDING claim can have its due-by set");
        }
        if (dueBy == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A new due-by is needed");
        }
        LocalDate old = claim.getDueBy();
        periods.requireOpen(sheetId, old);
        periods.requireOpen(sheetId, dueBy);
        Person person = person(sheetId, claim.getPersonId());
        claim.setDueBy(dueBy);
        claim.setDueBySet(true);
        Claim saved = claims.saveAndFlush(claim);
        audit.recordOnCommit(auditLine("CLAIM_DUE_BY_SET", sheetId, user, person, saved, saved.getNumber())
                + " old=" + old + " new=" + dueBy);
        rollup.recordChanges(sheetId, user, before);
        return saved;
    }

    /**
     * Raise a claim's proofs count by one. A SETTLED or VOID claim, or one in a closed period, is
     * refused.
     */
    @Transactional
    public Claim addProof(String sheetId, String user, long id, String kind) {
        if (kind != null && !Claim.PROOF_KINDS.contains(kind)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A proof is a receipt or a photo");
        }
        sheets.lock(sheetId, user);
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
        if (claim.getStatus() == ClaimStatus.SETTLED || claim.getStatus() == ClaimStatus.VOID) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "A " + claim.getStatus() + " claim cannot be given a proof");
        }
        periods.requireOpen(sheetId, claim.getDueBy());
        Person person = person(sheetId, claim.getPersonId());
        claim.addProof(kind);
        Claim saved = claims.saveAndFlush(claim);
        audit.recordOnCommit(auditLine("CLAIM_PROOF_ADDED", sheetId, user, person, saved, saved.getNumber())
                + " proofs=" + saved.getProofs() + (kind == null ? "" : " kind=" + kind));
        return saved;
    }

    /**
     * Remind an OPEN or PENDING claim: REMIND is written and the claim's reminded date becomes the
     * sheet's today. A claim in any other status, or one already reminded on the sheet's today, is
     * refused. When the sheet has an escalation gap and the claim's previous reminder was at least
     * that many days before the sheet's today, the claim is escalated: ESCALATE is written after
     * REMIND, once per claim ever.
     */
    @Transactional
    public Claim remind(String sheetId, String user, long id) {
        Sheet sheet = sheets.lock(sheetId, user);
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
        if (claim.getStatus() != ClaimStatus.OPEN && claim.getStatus() != ClaimStatus.PENDING) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only an OPEN or PENDING claim can be reminded");
        }
        LocalDate today = sheet.getToday();
        if (java.util.Objects.equals(today, claim.getRemindedOn())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The claim was already reminded today");
        }
        Person person = person(sheetId, claim.getPersonId());
        LocalDate previous = claim.getRemindedOn();
        Integer gap = sheet.getEscalateAfter();
        boolean escalate = gap != null && previous != null && !claim.isEscalated()
                && !previous.plusDays(gap).isAfter(today);
        claim.setRemindedOn(today);
        if (escalate) {
            claim.setEscalated(true);
        }
        Claim saved = claims.saveAndFlush(claim);
        audit("REMIND", sheetId, user, person, saved);
        if (escalate) {
            audit("ESCALATE", sheetId, user, person, saved);
        }
        return saved;
    }

    /**
     * Split an amount (more than 0.00 and less than the claim's amount) off an OPEN claim that is not
     * deferred and not in a closed period. The claim keeps the rest of its amount and loses any figure
     * a statement bound it to; a new OPEN claim with the split-off amount, the same date and note,
     * no number (it is numbered when settled), opened by the user and with a due-by fixed now from the terms in force on the
     * date, names the original's number as the claim it was split from. Only a role that may open a
     * claim may split one.
     */
    @Transactional
    public Claim split(String sheetId, String user, long id, BigDecimal amount) {
        Sheet sheet = sheets.lock(sheetId, user);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
        roles.requireAllowed(sheetId, user, Permission.OPEN, "Your role may not split a claim");
        if (claim.getStatus() != ClaimStatus.OPEN) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only an OPEN claim can be split");
        }
        if (claim.isDeferredOn(sheet.getToday())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A deferred claim cannot be split");
        }
        if (amount == null || amount.signum() <= 0 || amount.compareTo(claim.getAmount()) >= 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "The amount split off must be more than 0.00 and less than the claim's amount");
        }
        periods.requireOpen(sheetId, claim.getDueBy());
        Person person = person(sheetId, claim.getPersonId());
        claim.setAmount(claim.getAmount().subtract(amount));
        claim.unbind();
        Claim original = claims.saveAndFlush(claim);

        Claim part = new Claim(sheetId, claim.getPersonId(), amount.setScale(2, RoundingMode.UNNECESSARY),
                claim.getDate(), claim.getNote());
        // The part's due-by is fixed now, from the terms in force as it is made (the person's own,
        // else their grade's, else the sheet's), as a claim added now would be.
        LocalDate created = sheet.getToday() != null ? sheet.getToday() : claim.getDate();
        int partTerms = sheet.termsFor(created, person.gradeOn(created), person.termsOn(created));
        part.setDueBy(holidays.dueBy(sheetId, claim.getDate(), partTerms));
        part.setTerms(partTerms);
        part.setListSeq(claims.nextListSeq());
        // The part made into a soft-closed period (by its own due-by) is a late entry.
        part.setLateEntry(periods.periodOf(sheetId, part.getDueBy()).map(Period::isSoftClosed).orElse(false));
        part.setSplitFrom(original.getNumber());
        // The part carries the original's tags.
        part.setTags(original.getTags());
        // The part is OPEN and so has no number until it is settled.
        part.setOpenedBy(user);
        part.setStatus(ClaimStatus.OPEN);
        Claim saved = claims.saveAndFlush(part);
        logStatus(sheet, user, saved, person);
        audit.recordOnCommit(auditLine("CLAIM_SPLIT", sheetId, user, person, original, original.getNumber())
                + " into=" + (saved.getNumber() == null ? "" : saved.getNumber()));
        audit("CLAIM_OPENED", sheetId, user, person, saved);
        rollup.recordChanges(sheetId, user, before);
        return saved;
    }

    /**
     * Part-settle an OPEN claim: split the amount off exactly as {@link #split} does, then settle
     * the new claim at once as the user, exactly as a settle does (PENDING when the clerk limit says
     * so). The four-eyes rules and the proof rule are judged on the original claim, as it stands
     * before the split; the new claim's opener being the user does not stop the settle. Any refusal
     * refuses the whole action and changes nothing.
     */
    @Transactional
    public Claim partSettle(String sheetId, String user, long id, BigDecimal amount) {
        sheets.lock(sheetId, user);
        Claim original = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
        roles.requireAllowed(sheetId, user, Permission.SETTLE, "Your role may not settle a claim");
        if (original.getStatus() != ClaimStatus.OPEN) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only an OPEN claim can be part-settled");
        }
        if (user.equals(original.getOpenedBy())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The user who opened a claim cannot settle it");
        }
        if (user.equals(original.getEditedBy())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The user who last edited a claim cannot settle it");
        }
        Person person = person(sheetId, original.getPersonId());
        requireProofIfAboveThreshold(sheetId, user, original, person, settlingDue(sheetId, user, original, person));
        Claim part = split(sheetId, user, id, amount);
        return changeStatus(sheetId, user, part.getId(), ClaimStatus.SETTLED, null, true);
    }

    /** Refuses opening a claim with an empty note whose due (as the screen shows it) is above the
     *  note threshold in force on the claim's date (a due of n/a is above no threshold). */
    private void requireNoteIfAboveThreshold(String sheetId, String user, Claim claim) {
        if (claim.getNote() != null && !claim.getNote().isBlank()) {
            return;
        }
        Sheet sheet = sheets.lock(sheetId, user);
        BigDecimal threshold = sheet.noteThresholdOn(claim.getDate());
        if (threshold == null) {
            return;
        }
        BigDecimal due = shownDue(sheet, claim, person(sheetId, claim.getPersonId()));
        if (due != null && due.compareTo(threshold) > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "A claim whose due is above the note threshold needs a note to be opened");
        }
    }

    /** Refuses settling or approving a claim with no proofs whose due is above the proof threshold
     *  in force on the claim's date: its person's grade's (on that date) when one is set, else the
     *  sheet's (a due of n/a is above no threshold). */
    private void requireProofIfAboveThreshold(String sheetId, String user, Claim claim, Person person, BigDecimal due) {
        if (due == null) {
            return;
        }
        Sheet sheet = sheets.lock(sheetId, user);
        java.util.List<String> kinds = sheet.getProofKinds() == null ? java.util.List.of() : sheet.proofKindList();
        boolean proven = kinds.isEmpty() ? claim.getProofs() > 0
                : kinds.stream().allMatch(kind -> claim.proofsOfKind(kind) > 0);
        if (proven) {
            return;
        }
        BigDecimal threshold = sheet.proofThresholdFor(person.gradeOn(claim.getDate()), claim.getDate());
        if (threshold != null && due.compareTo(threshold) > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, kinds.isEmpty()
                    ? "A claim whose due is above the proof threshold needs a proof first"
                    : "A claim whose due is above the proof threshold needs a proof of each kind: " + String.join(",", kinds));
        }
    }

    /** A claim's figure from the grade's rate in force on its date, ignoring any statement, late
     *  charge and floor; null when no rate applies. */
    private BigDecimal liveFigure(Sheet sheet, Claim claim, Person person) {
        RoundingMode rounding = sheet.roundingOn(claim.roundingDay(number -> claims
                .findBySheetIdAndPersonIdAndNumber(sheet.getId(), claim.getPersonId(), number)
                .map(Claim::getDate)));
        return rates.forClaim(sheet.getId(), person.gradeOn(claim.getDate()), claim)
                .map(r -> r.dueOn(claim.getAmount(), rounding))
                .orElse(null);
    }

    /** What a candidate rate for a grade would change: how many claims would show a different due,
     *  and the sum of new due minus current due. */
    public record RatePreview(int count, BigDecimal diff) {
    }

    /**
     * Preview a candidate rate applied to a grade on every date: among the sheet's OPEN and PENDING
     * claims whose person is on the grade on the claim's date, those whose shown due would differ,
     * and the sum of the differences (a due of n/a counts as 0.00). A claim bound by a statement
     * keeps its figure; a settled claim is not counted. Nothing is saved.
     */
    @Transactional(readOnly = true)
    public RatePreview previewRate(String sheetId, String user, String grade, BigDecimal pct) {
        BigDecimal zero = BigDecimal.ZERO.setScale(2);
        List<Claim> live = claims.findBySheetIdOrderByListSeqDescIdDesc(sheetId).stream()
                .filter(c -> c.getStatus().isOpen() && c.getSettledDue() == null)
                .filter(c -> !c.isStated())
                .toList();
        if (live.isEmpty()) {
            return new RatePreview(0, zero);
        }
        Sheet sheet = sheets.load(sheetId, user);
        Rate candidate = new Rate(sheetId, grade, null, null, pct.setScale(2, RoundingMode.UNNECESSARY));
        Map<Long, Person> byId = new HashMap<>();
        int count = 0;
        BigDecimal diff = zero;
        for (Claim c : live) {
            Person person = byId.computeIfAbsent(c.getPersonId(), id -> person(sheetId, id));
            String onDate = person.gradeOn(c.getDate());
            if (!grade.equals(onDate)) {
                continue;
            }
            BigDecimal current = shownDue(sheet, c, person);
            RoundingMode rounding = sheet.roundingOn(c.roundingDay(number -> claims
                    .findBySheetIdAndPersonIdAndNumber(sheetId, c.getPersonId(), number).map(Claim::getDate)));
            BigDecimal next = sheet.dueOf(c, onDate, candidate.dueOn(c.getAmount(), rounding));
            BigDecimal a = current == null ? zero : current;
            BigDecimal b = next == null ? zero : next;
            if (current == null ? next != null : (next == null || current.compareTo(next) != 0)) {
                count++;
                diff = diff.add(b.subtract(a));
            }
        }
        return new RatePreview(count, diff.setScale(2, RoundingMode.HALF_EVEN));
    }

    /** The PENDING claim a steward (or the person's approver) is to approve or reject, in an open period. */
    private Claim pending(String sheetId, String user, long id) {
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
        if (roles.roleOf(sheetId, user) != Role.STEWARD
                && !user.equals(person(sheetId, claim.getPersonId()).getApprover())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Only a steward or the person's approver can approve or reject a claim");
        }
        if (claim.getStatus() != ClaimStatus.PENDING) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only a PENDING claim can be approved or rejected");
        }
        periods.requireOpen(sheetId, claim.getDueBy());
        return claim;
    }

    /**
     * The due a claim settles at now: the grade's rate figure on the claim's date (or, when bound,
     * the figure a statement bound it to, whether OPEN or PENDING) plus an overdue claim's late
     * charge as it stands on the sheet's today, raised last to the floor in force on the claim's
     * date (later rate or floor changes leave it alone once frozen). Null when no rate applies.
     */
    /** A claim's due as it stood at the end of {@code day}, as the as-of view works it out: every
     *  change made while the sheet's today was on or before the day counts, the day standing in for
     *  the sheet's today. A day after the sheet's today, or one on which the claim (or its person)
     *  was not yet on the sheet, is refused. Null when it had no figure then. */
    private BigDecimal dueAsOf(String sheetId, Claim claim, LocalDate day) {
        if (day.isAfter(sheets.today(sheetId))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A claim cannot be settled as of a date after today");
        }
        Map<String, Claim> claimsThen = history.asOf(sheetId, Claim.class, day);
        Claim was = claimsThen.get(String.valueOf(claim.getId()));
        Sheet sheetThen = history.sheetAsOf(sheetId, day);
        Person then = was == null ? null
                : history.asOf(sheetId, Person.class, day).get(String.valueOf(was.getPersonId()));
        if (was == null || then == null || sheetThen == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The claim was not on the sheet on that date");
        }
        List<List<Rate>> ratesThen = new ArrayList<>();
        ratesThen.add(List.copyOf(history.asOf(sheetId, Rate.class, day).values()));
        for (String ancestor : rateChain.ancestors(sheetId)) {
            ratesThen.add(List.copyOf(history.asOf(ancestor, Rate.class, day).values()));
        }
        String grade = then.gradeOn(was.getDate());
        BigDecimal figure;
        if (was.getSettledDue() != null) {
            figure = was.getSettledDue();
        } else if (was.isStated()) {
            figure = was.getStatedDue();
        } else {
            RoundingMode rounding = RollupService.rounding(java.util.Optional.of(sheetThen), was, claimsThen.values());
            figure = net.officefloor.hq.app.rate.RateChain.forClaim(ratesThen, grade, was)
                    .map(r -> r.dueOn(was.getAmount(), rounding)).orElse(null);
        }
        return sheetThen.dueOf(was, grade, figure);
    }

    private BigDecimal settlingDue(String sheetId, String user, Claim claim, Person person) {
        Sheet sheet = sheets.load(sheetId, user);
        // A correction rounds by the date of the claim it corrects.
        RoundingMode rounding = sheet.roundingOn(claim.roundingDay(number -> claims
                .findBySheetIdAndPersonIdAndNumber(sheetId, claim.getPersonId(), number).map(Claim::getDate)));
        BigDecimal figure = claim.isStated() ? claim.getStatedDue()
                : rates.forClaim(sheetId, person.gradeOn(claim.getDate()), claim)
                        .map(r -> r.dueOn(claim.getAmount(), rounding))
                        .orElse(null);
        return sheet.liveDue(claim, person.gradeOn(claim.getDate()), figure);
    }

    /** Write a claim's new status to its log, with the sheet's today and the claim's due as it is
     *  shown now. */
    private void logStatus(Sheet sheet, String user, Claim claim, Person person) {
        log.save(new ClaimLogEntry(sheet.getId(), claim.getId(), claim.getStatus(), user, sheet.getToday(),
                shownDue(sheet, claim, person)));
    }

    /** A claim's due as the screen shows it: its settled figure, else (OPEN or PENDING alike) the figure its
     *  person's last statement bound it to, else its live figure; plus any late charge as it stands
     *  on the sheet's today. Null when it has no figure. */
    private BigDecimal shownDue(Sheet sheet, Claim claim, Person person) {
        BigDecimal figure;
        if (claim.getSettledDue() != null) {
            figure = claim.getSettledDue();
        } else if (claim.isStated()) {
            figure = claim.getStatedDue();
        } else {
            RoundingMode rounding = sheet.roundingOn(claim.roundingDay(number -> claims
                    .findBySheetIdAndPersonIdAndNumber(sheet.getId(), claim.getPersonId(), number)
                    .map(Claim::getDate)));
            figure = rates.forClaim(sheet.getId(), person.gradeOn(claim.getDate()), claim)
                    .map(r -> r.dueOn(claim.getAmount(), rounding))
                    .orElse(null);
        }
        return sheet.dueOf(claim, person.gradeOn(claim.getDate()), figure);
    }

    private static String dueText(Claim claim) {
        return claim.getSettledDue() == null ? "n/a" : claim.getSettledDue().toPlainString();
    }

    /** Refuse opening a claim of a person flagged on the sheet's today to anyone but a steward. */
    private void requireFlagAllows(String sheetId, String user, Claim claim) {
        Person person = person(sheetId, claim.getPersonId());
        if (person.flaggedOn(sheets.today(sheetId)) && roles.roleOf(sheetId, user) != Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Only a steward may open a claim of a flagged person");
        }
    }

    /** Refuse opening a claim when the period its due-by falls in caps open claims and its person
     *  already has that many OPEN or PENDING claims in it. */
    private void requireUnderPeriodCap(String sheetId, Claim claim) {
        Period period = periods.periodOf(sheetId, claim.getDueBy()).orElse(null);
        if (period == null || period.getClaimCap() == null) {
            return;
        }
        long held = claims.findBySheetIdAndPersonId(sheetId, claim.getPersonId()).stream()
                .filter(c -> !c.getId().equals(claim.getId()))
                .filter(c -> c.getStatus() == ClaimStatus.OPEN || c.getStatus() == ClaimStatus.PENDING)
                .filter(c -> c.getDueBy() != null && period.contains(c.getDueBy()))
                .count();
        if (held >= period.getClaimCap()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "The person already has " + period.getClaimCap() + " open claims in period " + period.getName());
        }
    }

    /** Refuse opening a claim when the sheet sets a maximum of open claims per person and its
     *  person already has that many OPEN or PENDING claims. */
    private void requireUnderMaxOpen(String sheetId, String user, Claim claim) {
        Integer max = sheets.lock(sheetId, user).getMaxOpen();
        if (max == null) {
            return;
        }
        long held = claims.findBySheetIdAndPersonId(sheetId, claim.getPersonId()).stream()
                .filter(c -> !c.getId().equals(claim.getId()))
                .filter(c -> c.getStatus() == ClaimStatus.OPEN || c.getStatus() == ClaimStatus.PENDING)
                .count();
        if (held >= max) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "The person already has " + max + " open claims");
        }
    }

    /** Give a settled claim that has none its number (see {@link #number}); a claim already
     *  numbered keeps its number. */
    private void numberIfNone(String sheetId, String user, Claim claim) {
        if (claim.getNumber() == null) {
            number(sheetId, user, claim);
        }
    }

    /** Give a claim being settled its number: while period numbering is on (a from-date set and the
     *  sheet's today on or after it) the next in the period its due-by falls in, or in the X sequence
     *  when it is in no period; otherwise the sheet's next sheet-wide number within the fiscal year
     *  of its due-by (FY<year>-<n>, shared across the tree). */
    private void number(String sheetId, String user, Claim claim) {
        Sheet sheet = sheets.lock(sheetId, user);
        if (!sheet.periodNumberingOn()) {
            // Sheet-wide numbering restarts each fiscal year: the year of the date that places the
            // claim in a period (its due-by).
            LocalDate placing = claim.getDueBy() != null ? claim.getDueBy() : claim.getDate();
            int year = sheets.fiscalYearOf(sheetId, placing);
            claim.setFiscalNumber(year, sheets.nextFiscalClaimNumber(sheetId, user, year));
            return;
        }
        String series = periods.periodOf(sheetId, claim.getDueBy()).map(Period::getName).orElse(NO_PERIOD_SERIES);
        claim.setPeriodNumber(series, nextSeq(sheetId, series));
    }

    /** Give a claim arriving on the sheet from another (a transfer) the sheet's next number, as
     *  though it were being opened now. */
    public void numberArriving(String sheetId, String user, Claim claim) {
        number(sheetId, user, claim);
    }

    /** Give a moved claim the next number in the sequence it would be numbered in now; its old
     *  number is never given out again (a period number is kept as retired, and the sheet-wide
     *  sequence never goes back). A draft has no number and gets none. */
    private void renumber(String sheetId, String user, Claim claim) {
        if (claim.getNumber() == null) {
            return;
        }
        if (claim.getNumberSeries() != null && claim.getNumberSeq() != null) {
            claims.retireNumber(sheetId, claim.getNumberSeries(), claim.getNumberSeq());
        }
        number(sheetId, user, claim);
    }

    /** The next place in a period-number series: past every number given out in it, including
     *  those re-dated claims gave up. */
    private long nextSeq(String sheetId, String series) {
        Long last = claims.maxNumberSeq(sheetId, series);
        Long retired = claims.maxRetiredNumberSeq(sheetId, series);
        long max = Math.max(last == null ? 0 : last, retired == null ? 0 : retired);
        return max + 1;
    }

    /** The series a claim dated in no period is numbered in under period numbering. */
    static final String NO_PERIOD_SERIES = "X";

    /** Whether a clerk's settling is above the clerk limit in force on the claim's date (the
     *  person's grade's limit when one is set, else the sheet's; a due of n/a is within any limit);
     *  a steward is bound by no limit. */
    private boolean aboveClerkLimit(String sheetId, String user, Person person, Claim claim, BigDecimal due) {
        if (due == null || roles.roleOf(sheetId, user) == Role.STEWARD) {
            return false;
        }
        BigDecimal limit = roles.clerkLimit(sheetId, person.gradeOn(sheets.today(sheetId)), claim.getDate());
        return limit != null && due.compareTo(limit) > 0;
    }

    /** A negative amount (a correction) must name, by number, a SETTLED claim of the same person;
     *  a claim of 0.00 or more corrects nothing. */
    private void requireValidCorrection(String sheetId, long personId, BigDecimal amount, String corrects,
            Long self) {
        if (amount.signum() >= 0) {
            if (corrects != null) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Only a negative amount can correct a claim");
            }
            return;
        }
        Claim target = corrects == null ? null : claims.findBySheetIdAndPersonIdAndNumber(sheetId, personId, corrects)
                .filter(c -> c.getStatus() == ClaimStatus.SETTLED)
                .orElse(null);
        if (target == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "A negative amount must correct a settled claim of the same person");
        }
        // A correction may not exceed what remains of its target: the target's amount less the corrections
        // already made against it (void or deleted ones, and the claim being edited, left out).
        BigDecimal remaining = target.getAmount();
        for (Claim c : claims.findBySheetIdAndPersonId(sheetId, personId)) {
            if (corrects.equals(c.getCorrects()) && !c.getId().equals(self)
                    && c.getStatus() != ClaimStatus.VOID && c.getStatus() != ClaimStatus.DELETED) {
                remaining = remaining.add(c.getAmount());
            }
        }
        if (amount.negate().compareTo(remaining) > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "A correction may not exceed what remains of the claim it corrects");
        }
    }

    /** Refuses a claim dated after the person's retirement date. */
    private static void requireNotRetired(Person person, LocalDate day) {
        if (!person.acceptsClaimOn(day)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "The claim is dated after the person's retirement date");
        }
    }

    private Person person(String sheetId, long personId) {
        return people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
    }

    private void audit(String event, String sheetId, String user, Person person, Claim claim) {
        audit(event, sheetId, user, person, claim, claim.getNumber());
    }

    /** An audit line about a claim; a claim with a number carries it at the end. */
    private void audit(String event, String sheetId, String user, Person person, Claim claim, String number) {
        audit.recordOnCommit(auditLine(event, sheetId, user, person, claim, number));
    }

    private static String auditLine(String event, String sheetId, String user, Person person, Claim claim,
            String number) {
        return (event + " sheet=" + sheetId + " by=" + user
                + " person=" + person.getName()
                + " amount=" + claim.getAmount().setScale(2, RoundingMode.UNNECESSARY).toPlainString()
                + " date=" + claim.getDate()
                + (number != null ? " number=" + number : ""));
    }

    private LocalDate dateOrToday(String sheetId, LocalDate date) {
        return date != null ? date : sheets.today(sheetId);
    }

    /** An external reference as entered, trimmed; blank is none. */
    static String refOf(String ref) {
        return ref == null || ref.isBlank() ? null : ref.trim();
    }

    /** Tags as entered, comma separated: each trimmed and lower-cased, blanks and repeats dropped,
     *  sorted and joined with commas; null when there are none. */
    public static String tagsOf(String tags) {
        if (tags == null) {
            return null;
        }
        java.util.TreeSet<String> set = new java.util.TreeSet<>();
        for (String t : tags.split(",")) {
            String tag = t.trim().toLowerCase(java.util.Locale.ROOT);
            if (!tag.isEmpty()) {
                set.add(tag);
            }
        }
        return set.isEmpty() ? null : String.join(",", set);
    }

    /** Remember each of the tags as used on the sheet. */
    private void recordTags(String sheetId, String tags) {
        if (tags != null) {
            for (String tag : tags.split(",")) {
                sheetTags.record(sheetId, tag);
            }
        }
    }

    static ResponseStatusException refUsed() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "That reference is already used on the sheet");
    }

    private static String noteOf(String note) {
        return note == null ? "" : note.trim();
    }
}
