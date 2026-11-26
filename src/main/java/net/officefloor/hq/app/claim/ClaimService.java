package net.officefloor.hq.app.claim;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.period.ClosedPeriodException;
import net.officefloor.hq.app.period.Period;
import net.officefloor.hq.app.period.PeriodRepository;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonNotFoundException;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.rate.RateRepository;
import net.officefloor.hq.app.role.PermissionDeniedException;
import net.officefloor.hq.app.role.Role;
import net.officefloor.hq.app.role.RoleService;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetService;
import net.officefloor.hq.app.watch.WatchService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Keeps the people's claims on a sheet: lists them (newest first), adds one to a person, edits
 * a DRAFT one (an OPEN claim is voided and added anew instead) and moves it through its statuses.
 * A claim given no date takes the sheet's today.
 */
@Service
public class ClaimService {

    private final ClaimRepository claims;
    private final PersonRepository people;
    private final RateRepository rates;
    private final SheetService sheets;
    private final Audit audit;
    private final RollupService rollup;
    private final PeriodRepository periods;
    private final RoleService roles;
    private final ClaimLogRepository log;
    private final WatchService watches;
    private final net.officefloor.hq.app.holiday.HolidayService holidays;
    private final SheetTagRepository sheetTags;
    private final net.officefloor.hq.app.voidreason.VoidReasonService voidReasons;
    private final ClaimCommentRepository comments;
    private final ClaimLineRepository lines;
    private final ClaimShareRepository shares;

    public ClaimService(ClaimRepository claims, PersonRepository people, RateRepository rates, SheetService sheets,
                        Audit audit, RollupService rollup, PeriodRepository periods, RoleService roles,
                        ClaimLogRepository log, WatchService watches, net.officefloor.hq.app.holiday.HolidayService holidays,
                        SheetTagRepository sheetTags, net.officefloor.hq.app.voidreason.VoidReasonService voidReasons,
                        ClaimCommentRepository comments, ClaimLineRepository lines, ClaimShareRepository shares) {
        this.shares = shares;
        this.comments = comments;
        this.lines = lines;
        this.voidReasons = voidReasons;
        this.sheetTags = sheetTags;
        this.watches = watches;
        this.holidays = holidays;
        this.log = log;
        this.roles = roles;
        this.periods = periods;
        this.claims = claims;
        this.people = people;
        this.rates = rates;
        this.sheets = sheets;
        this.audit = audit;
        this.rollup = rollup;
    }

    /**
     * Makes the claims a bulk settle settled (SETTLED or PENDING) the sheet's next settle batch,
     * each claim showing its number, and records BATCH_SETTLED with how many are in the batch and
     * the frozen figures of those SETTLED added up. Nothing when none were settled.
     */
    @Transactional
    public void markSettleBatch(String sheetId, String user, List<Long> settledIds) {
        if (settledIds.isEmpty()) {
            return;
        }
        int batch = sheets.takeSettleBatch(sheetId);
        BigDecimal total = BigDecimal.ZERO.setScale(2);
        for (Long id : settledIds) {
            Claim claim = claims.findByIdAndSheetId(id, sheetId).orElse(null);
            if (claim == null) {
                continue;
            }
            claim.setSettleBatch(batch);
            if (claim.getStatus() == ClaimStatus.SETTLED && claim.getSettledDue() != null) {
                total = total.add(claim.getSettledDue());
            }
        }
        audit.recordOnCommit("BATCH_SETTLED sheet=" + sheetId + " by=" + user.strip() + " batch=" + batch
                + " count=" + settledIds.size() + " total=" + total.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString());
    }

    @Transactional(readOnly = true)
    public List<Claim> list(String sheetId) {
        sheets.get(sheetId);
        return claims.findBySheetIdOrderByListedDescIdDesc(sheetId);
    }

    @Transactional
    public Claim add(String sheetId, String user, Long personId, BigDecimal amount, LocalDate date, String note,
                     String corrects) {
        return add(sheetId, user, personId, amount, date, note, corrects, null);
    }

    /** Adds a claim carrying the external reference {@code ref} (trimmed; blank is none), refused when the sheet already uses it. */
    @Transactional
    public Claim add(String sheetId, String user, Long personId, BigDecimal amount, LocalDate date, String note,
                     String corrects, String ref) {
        return add(sheetId, user, personId, amount, date, note, corrects, ref, null);
    }

    /**
     * Adds a claim carrying {@code tags} (comma-separated: each trimmed and lower-cased, blanks and
     * repeats dropped); CLAIM_ADDED names them, sorted, at its end when there are any.
     */
    @Transactional
    public Claim add(String sheetId, String user, Long personId, BigDecimal amount, LocalDate date, String note,
                     String corrects, String ref, String tags) {
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Person person = people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, personId));
        LocalDate on = date != null ? date : sheets.get(sheetId).entryDateInForce();
        // The due-by is fixed now, from the person's own terms, else those of their grade, else the
        // sheet's, each in force on the day the claim is created (the sheet's today), counted from the
        // claim's date; later changes to the terms or the claim's date leave it as it is.
        // The claim belongs to the period containing it.
        int terms = termsFor(sheetId, person, sheets.today(sheetId));
        LocalDate due = holidays.businessDaysAfter(sheetId, on, terms);
        requireOpenPeriod(sheetId, due);
        requireNotRetired(person, on);
        corrects = cleanNumber(corrects);
        requireValidCorrection(sheetId, personId, null, amount, corrects);
        ref = cleanRef(ref);
        requireUniqueRef(sheetId, null, ref);
        Claim fresh = new Claim(sheetId, personId, money(amount), on, clean(note));
        fresh.setCorrects(corrects);
        fresh.setRef(ref);
        fresh.setTags(cleanTags(tags));
        // Added while its period (by its due-by) is soft-closed: a late entry.
        fresh.setLateEntry(periods.softClosedOn(sheetId, due));
        fresh.setDueBy(due);
        fresh.setTerms(terms);
        fresh.setListed(claims.nextListed());
        Claim claim = claims.saveAndFlush(fresh);
        logStatus(claim, user, person);
        audit.recordOnCommit(record("CLAIM_ADDED", sheetId, user, person, claim)
                + (claim.getRef() != null ? " ref=" + claim.getRef() : "")
                + (claim.getTags().isEmpty() ? "" : " tags=" + String.join(",", claim.getTags())));
        useTags(sheetId, claim.getTags());
        if (claim.isLateEntry()) {
            audit.recordOnCommit(record("LATE_ENTRY", sheetId, user, person, claim));
        }
        rollup.recordChanges(sheetId, user, before);
        return claim;
    }

    @Transactional
    public Claim edit(String sheetId, String user, Long id, BigDecimal amount, LocalDate date, String note,
                      String corrects, String ref) {
        return edit(sheetId, user, id, amount, date, note, corrects, ref, null, false);
    }

    /**
     * Edits a DRAFT claim; {@code tags} replaces its tags when {@code withTags} (an editor's save),
     * else its tags are kept (a save that does not carry them, such as the row's own amount).
     */
    @Transactional
    public Claim edit(String sheetId, String user, Long id, BigDecimal amount, LocalDate date, String note,
                      String corrects, String ref, String tags, boolean withTags) {
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ClaimNotFoundException(sheetId, id));
        if (claim.getStatus() != ClaimStatus.DRAFT) {
            throw new ClaimNotEditableException(id, claim.getStatus());
        }
        if (claim.isLockedAgainst(user.strip())) {
            throw new ClaimLockedException(id, claim.getLockedBy());
        }
        LocalDate on = dateOrToday(sheetId, date);
        // Its period follows its due-by, which an edit leaves as it is.
        requireOpenPeriod(sheetId, claim.getDueBy());
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, claim.getPersonId()));
        requireNotRetired(person, on);
        // A claim with lines takes its amount from them: an edit may not type another.
        List<ClaimLine> itsLines = lines.findByClaimIdOrderByIdAsc(claim.getId());
        if (!itsLines.isEmpty() && money(amount).compareTo(linesTotal(itsLines)) != 0) {
            throw new ClaimLineException("Claim " + id + " has lines: its amount is theirs, "
                    + linesTotal(itsLines).toPlainString());
        }
        corrects = cleanNumber(corrects);
        requireValidCorrection(sheetId, person.getId(), claim.getId(), amount, corrects);
        ref = cleanRef(ref);
        requireUniqueRef(sheetId, claim.getId(), ref);
        claim.setRef(ref);
        if (withTags) {
            claim.setTags(cleanTags(tags));
            useTags(sheetId, claim.getTags());
        }
        claim.setAmount(money(amount));
        claim.setCorrects(corrects);
        claim.setDate(on);
        claim.setNote(clean(note));
        claim.setEditedBy(user.strip());
        // A save closes the editor: the claim is unlocked.
        claim.setLockedBy(null);
        claims.flush();
        audit.recordOnCommit(record("CLAIM_EDITED", sheetId, user, person, claim));
        rollup.recordChanges(sheetId, user, before);
        return claim;
    }

    /**
     * Gives a plan's claim a new amount: a DRAFT one is edited exactly as the claim form would save it
     * with only its amount changed (its date, note, correction, reference and tags kept), writing
     * CLAIM_EDITED; a claim in any other status, or one no longer kept, is left as it is. A refused
     * edit throws, refusing the whole change.
     */
    @Transactional
    public void changeDraftAmount(String user, Long id, BigDecimal amount) {
        Claim claim = claims.findById(id).orElse(null);
        if (claim == null || claim.getStatus() != ClaimStatus.DRAFT) {
            return;
        }
        edit(claim.getSheetId(), user, claim.getId(), amount, claim.getDate(), claim.getNote(),
                claim.getCorrects(), claim.getRef(), null, false);
    }

    /**
     * Opens a claim's editor for {@code user}: locks the claim against everyone else's edits until
     * they save or cancel it, or the sheet's today changes. Refused (409) for a claim that is not a
     * DRAFT or is dated in a closed period, and (423) while another user has its editor open; a
     * refusal takes no lock. A user has one editor open at a time: opening one releases any other
     * lock they hold on the sheet.
     */
    @Transactional
    public Claim lock(String sheetId, String user, Long id) {
        sheets.lock(sheetId);
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ClaimNotFoundException(sheetId, id));
        if (claim.getStatus() != ClaimStatus.DRAFT) {
            throw new ClaimNotEditableException(id, claim.getStatus());
        }
        requireOpenPeriod(sheetId, claim.getDueBy());
        String by = user.strip();
        if (claim.isLockedAgainst(by)) {
            throw new ClaimLockedException(id, claim.getLockedBy());
        }
        claims.unlockHeldBy(sheetId, by, id);
        Claim fresh = claims.findByIdAndSheetId(id, sheetId).orElseThrow();
        fresh.setLockedBy(by);
        claims.flush();
        return fresh;
    }

    /** Cancels {@code user}'s editor on a claim: releases their lock (another user's lock stays). */
    @Transactional
    public Claim unlock(String sheetId, String user, Long id) {
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ClaimNotFoundException(sheetId, id));
        if (user.strip().equals(claim.getLockedBy())) {
            claim.setLockedBy(null);
            claims.flush();
        }
        return claim;
    }

    /** Releases every claim lock on the sheet: its today changed. */
    @Transactional
    public void unlockAll(String sheetId) {
        claims.unlockAll(sheetId);
    }

    /**
     * Moves a claim to {@code next} (OPEN, SETTLED or VOID) and records it; a change its current
     * status does not allow is refused and writes nothing. A clerk settling a claim whose due is
     * above the clerk limit makes it PENDING instead, for a steward to approve or reject.
     */
    @Transactional
    public Claim changeStatus(String sheetId, String user, Long id, ClaimStatus next) {
        return changeStatus(sheetId, user, id, next, null);
    }

    /**
     * As {@link #changeStatus(String, String, Long, ClaimStatus)}, voiding with {@code voidReason}: while
     * the sheet's void reasons are not empty a void needs one of them (refused, 422, otherwise).
     */
    @Transactional
    public Claim changeStatus(String sheetId, String user, Long id, ClaimStatus next, String voidReason) {
        return changeStatus(sheetId, user, id, next, voidReason, null, null);
    }

    /**
     * Part-settles an OPEN claim: {@code amount} is split off it exactly as {@link #split} does, and
     * the new claim is settled at once by {@code user} exactly as settling does (PENDING when the clerk
     * limit says so). The four-eyes rules and the proof rule are judged on the original claim as it
     * was before the split. A split or settle that would be refused refuses the whole action and
     * changes nothing.
     */
    @Transactional
    public Claim partSettle(String sheetId, String user, Long id, BigDecimal amount) {
        sheets.lock(sheetId);
        Claim original = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ClaimNotFoundException(sheetId, id));
        // The rules judged on the original are taken from it as it stands before the split.
        String openedBy = original.getOpenedBy();
        String editedBy = original.getEditedBy();
        Person person = people.findByIdAndSheetId(original.getPersonId(), sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, original.getPersonId()));
        Runnable proof = proofCheck(sheetId, original, person);
        Claim created = split(sheetId, user, id, amount);
        return changeStatus(sheetId, user, created.getId(), ClaimStatus.SETTLED, null,
                new String[] {openedBy, editedBy}, proof);
    }

    /** The proof rule judged now on {@code claim}, to throw later if it refuses. */
    private Runnable proofCheck(String sheetId, Claim claim, Person person) {
        try {
            requireProof(sheetId, claim, person, "settled");
            return () -> {};
        } catch (RuntimeException e) {
            return () -> { throw e; };
        }
    }

    /**
     * As above; {@code fourEyes} (opener, last editor) and {@code proof}, when given, stand in for the
     * claim's own four-eyes rules and proof rule when settling.
     */
    private Claim changeStatus(String sheetId, String user, Long id, ClaimStatus next, String voidReason,
                               String[] fourEyes, Runnable proof) {
        return changeStatus(sheetId, user, id, next, voidReason, fourEyes, proof, null, null);
    }

    /**
     * The claim's due as it stands in the store the call reads (the as-of view's, for a date), or
     * none when the claim is not on the sheet there. See {@link SettleAsOfService}.
     */
    @Transactional(readOnly = true)
    public SettleAsOfService.DueThen dueThen(String sheetId, Long id) {
        return claims.findByIdAndSheetId(id, sheetId)
                .flatMap(c -> people.findByIdAndSheetId(c.getPersonId(), sheetId)
                        .map(p -> new SettleAsOfService.DueThen(due(c, p))))
                .orElse(null);
    }

    /**
     * Settles an OPEN claim exactly as {@link #changeStatus} does, freezing {@code dueThen} (its due
     * as it stood at the end of {@code on}) instead of its due now; CLAIM_SETTLED ends with on=<date>.
     */
    @Transactional
    public Claim settleAsOf(String sheetId, String user, Long id, LocalDate on, BigDecimal dueThen) {
        return changeStatus(sheetId, user, id, ClaimStatus.SETTLED, null, null, null, on, dueThen);
    }

    /** As above; {@code asOf}, when given, settles as of that date at {@code dueThen}. */
    private Claim changeStatus(String sheetId, String user, Long id, ClaimStatus next, String voidReason,
                               String[] fourEyes, Runnable proof, LocalDate asOf, BigDecimal dueThen) {
        // Lock the sheet first: claims on it change status one at a time, so its numbers are given
        // out in order, with no gaps, and a claim is never settled (numbered) twice.
        sheets.lock(sheetId);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ClaimNotFoundException(sheetId, id));
        requireOpenPeriod(sheetId, claim.getDueBy());
        boolean voidingSettled = next == ClaimStatus.VOID && claim.getStatus() == ClaimStatus.SETTLED;
        if (!voidingSettled && !claim.getStatus().canBecome(next)) {
            throw new ClaimStatusChangeException(id, claim.getStatus(), next);
        }
        String by = user.strip();
        if (voidingSettled) {
            requireVoidableSettled(sheetId, by, claim);
        }
        roles.requireAllowed(sheetId, by, switch (next) {
            case OPEN -> "open";
            case SETTLED -> "settle";
            case VOID -> "void";
            default -> throw new IllegalStateException();
        });
        String reason = next == ClaimStatus.VOID ? voidReasons.requireReason(sheetId, voidReason) : null;
        if (next == ClaimStatus.SETTLED && claim.isDeferredOn(sheets.today(sheetId))) {
            throw new DeferException("Claim " + id + " is deferred until " + claim.getDeferredUntil()
                    + ": it cannot be settled before then");
        }
        String openedBy = fourEyes != null ? fourEyes[0] : claim.getOpenedBy();
        String editedBy = fourEyes != null ? fourEyes[1] : claim.getEditedBy();
        if (next == ClaimStatus.SETTLED && by.equals(openedBy)) {
            throw new SelfSettleException(id, by);
        }
        if (next == ClaimStatus.SETTLED && by.equals(editedBy)) {
            throw new SelfSettleException(id, by, "last edited");
        }
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, claim.getPersonId()));
        if (next == ClaimStatus.SETTLED && proof != null) {
            proof.run();
        } else if (next == ClaimStatus.SETTLED) {
            requireProof(sheetId, claim, person, "settled");
        }
        if (next == ClaimStatus.OPEN && person.isFlaggedOn(sheets.today(sheetId))
                && roles.roleOf(sheetId, by) != Role.STEWARD) {
            throw new PermissionDeniedException(person.getName() + " is flagged (" + person.getFlagReason()
                    + ") until " + person.getFlagUntil() + ": only a steward may open their claims");
        }
        if (next == ClaimStatus.OPEN) {
            requireNote(sheetId, claim, person);
            requireUnderCap(sheetId, claim);
            requireUnderMaxOpen(sheetId, claim, person);
        }
        if (next == ClaimStatus.SETTLED && aboveClerkLimit(sheetId, by, claim, person)) {
            next = ClaimStatus.PENDING;
        }
        if (next == ClaimStatus.OPEN && aboveReviewThreshold(sheetId, claim, person)) {
            next = ClaimStatus.REVIEW;
        }
        // Taken while the claim is still OPEN, so the late charge it carries now is frozen in with it.
        BigDecimal settledDue = next != ClaimStatus.SETTLED ? null : asOf != null ? dueThen : due(claim, person);
        claim.setStatus(next);
        if (next == ClaimStatus.VOID) {
            claim.setVoidReason(reason);
        }
        if (next == ClaimStatus.OPEN) {
            // no number until it is settled
            claim.setOpenedBy(by);
        }
        if (next == ClaimStatus.REVIEW) {
            // opened, but held for a steward's review: no number until then
            claim.setOpenedBy(by);
            claim.setReviewDay(sheets.today(sheetId));
        }
        if (next == ClaimStatus.PENDING) {
            claim.setPendingDay(sheets.today(sheetId));
        }
        if (next == ClaimStatus.SETTLED) {
            // Settling fixes the due the claim shows now: the figure its person's last statement bound
            // it to, else its due at the person's grade rate in force on the claim's date; with
            // neither it stays live.
            claim.setSettledDue(settledDue);
            numberOnSettle(sheetId, claim);
        }
        claims.flush();
        logStatus(claim, by, person);
        String event = switch (next) {
            case OPEN -> "CLAIM_OPENED";
            case PENDING -> "CLAIM_PENDING";
            case SETTLED -> "CLAIM_SETTLED";
            case VOID -> "CLAIM_VOIDED";
            case REVIEW -> "CLAIM_REVIEW";
            case DRAFT, DELETED -> throw new IllegalStateException();
        };
        audit.recordOnCommit(record(event, sheetId, user, person, claim)
                + (next == ClaimStatus.SETTLED ? " due=" + shownSettledDue(claim) : "")
                + (voidingSettled ? " reversed=" + shownSettledDue(claim) : "")
                + (reason != null ? " reason=" + reason : "")
                + (asOf != null && next == ClaimStatus.SETTLED ? " on=" + asOf : ""));
        if (next == ClaimStatus.SETTLED) {
            watches.notifyWatchers(sheetId, by, person, claim.getNumber());
        }
        rollup.recordChanges(sheetId, user, before);
        return claim;
    }

    /**
     * Deletes a DRAFT claim: it becomes DELETED, counts nowhere and can no longer be edited, opened or
     * voided; its log gains a DELETED line and CLAIM_DELETED is written. Refused (409) for any other
     * status or a claim whose due-by is in a closed period.
     */
    @Transactional
    public Claim delete(String sheetId, String user, Long id) {
        sheets.lock(sheetId);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ClaimNotFoundException(sheetId, id));
        requireOpenPeriod(sheetId, claim.getDueBy());
        if (claim.getStatus() != ClaimStatus.DRAFT) {
            throw new ClaimStatusChangeException(id, claim.getStatus(), ClaimStatus.DELETED);
        }
        if (claim.isLockedAgainst(user.strip())) {
            throw new ClaimLockedException(id, claim.getLockedBy());
        }
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, claim.getPersonId()));
        claim.setStatus(ClaimStatus.DELETED);
        claim.setLockedBy(null);
        claims.flush();
        logStatus(claim, user, person);
        audit.recordOnCommit(record("CLAIM_DELETED", sheetId, user, person, claim));
        rollup.recordChanges(sheetId, user, before);
        return claim;
    }

    /**
     * Restores a DELETED claim to DRAFT, only on the sheet-today it was deleted (as its log records
     * it); its log gains a DRAFT line and CLAIM_RESTORED is written. Refused (409) for any other
     * status, a later day, or a claim whose due-by is in a closed period.
     */
    @Transactional
    public Claim restore(String sheetId, String user, Long id) {
        sheets.lock(sheetId);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ClaimNotFoundException(sheetId, id));
        requireOpenPeriod(sheetId, claim.getDueBy());
        if (claim.getStatus() != ClaimStatus.DELETED) {
            throw new ClaimStatusChangeException(id, claim.getStatus(), ClaimStatus.DRAFT);
        }
        List<ClaimLogEntry> entries = log.findByClaimIdOrderByIdAsc(claim.getId());
        LocalDate deletedOn = null;
        for (ClaimLogEntry e : entries) {
            if (e.getStatus() == ClaimStatus.DELETED) {
                deletedOn = e.getOn();
            }
        }
        LocalDate today = sheets.today(sheetId);
        if (deletedOn == null || !deletedOn.equals(today)) {
            throw new ClaimStatusChangeException(id, ClaimStatus.DELETED, ClaimStatus.DRAFT);
        }
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, claim.getPersonId()));
        claim.setStatus(ClaimStatus.DRAFT);
        claims.flush();
        logStatus(claim, user, person);
        audit.recordOnCommit(record("CLAIM_RESTORED", sheetId, user, person, claim));
        rollup.recordChanges(sheetId, user, before);
        return claim;
    }

    /**
     * A steward approves a PENDING claim: it becomes SETTLED, its due frozen at the live figure (with
     * any late charge) it shows now. Refused (403) to a clerk and to the user who opened it, and
     * (409) for a claim that is not PENDING.
     */
    @Transactional
    public Claim approve(String sheetId, String user, Long id) {
        sheets.lock(sheetId);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Claim claim = pending(sheetId, id, ClaimStatus.SETTLED);
        String by = user.strip();
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, claim.getPersonId()));
        requireSteward(sheetId, by, person, "approve");
        if (by.equals(claim.getOpenedBy())) {
            throw new ApprovalException("Claim " + id + " was opened by " + by + ", who cannot also approve it");
        }
        if (by.equals(claim.getEditedBy())) {
            throw new ApprovalException("Claim " + id + " was last edited by " + by + ", who cannot also approve it");
        }
        requireProof(sheetId, claim, person, "approved");
        BigDecimal settledDue = due(claim, person);
        claim.setStatus(ClaimStatus.SETTLED);
        claim.setSettledDue(settledDue);
        numberOnSettle(sheetId, claim);
        claims.flush();
        logStatus(claim, by, person);
        audit.recordOnCommit(record("CLAIM_APPROVED", sheetId, user, person, claim)
                + " due=" + shownSettledDue(claim));
        watches.notifyWatchers(sheetId, by, person, claim.getNumber());
        rollup.recordChanges(sheetId, user, before);
        return claim;
    }

    /**
     * A steward reviews a REVIEW claim: it becomes OPEN, still with no number (CLAIM_REVIEWED, then
     * CLAIM_OPENED). It keeps the user who opened it. Refused (403) to anyone but a
     * steward, and (409) for a claim that is not REVIEW or is in a closed period.
     */
    @Transactional
    public Claim review(String sheetId, String user, Long id) {
        sheets.lock(sheetId);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ClaimNotFoundException(sheetId, id));
        requireOpenPeriod(sheetId, claim.getDueBy());
        if (claim.getStatus() != ClaimStatus.REVIEW) {
            throw new ClaimStatusChangeException(id, claim.getStatus(), ClaimStatus.OPEN);
        }
        String by = user.strip();
        if (roles.roleOf(sheetId, by) != Role.STEWARD) {
            throw new ApprovalException(by + " is not a steward: only a steward can review a claim");
        }
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, claim.getPersonId()));
        audit.recordOnCommit(record("CLAIM_REVIEWED", sheetId, user, person, claim));
        claim.setStatus(ClaimStatus.OPEN);
        claims.flush();
        logStatus(claim, by, person);
        audit.recordOnCommit(record("CLAIM_OPENED", sheetId, user, person, claim));
        rollup.recordChanges(sheetId, user, before);
        return claim;
    }

    /**
     * A steward assigns a REVIEW claim's review to a user (REVIEW_ASSIGNED ... user=&lt;user&gt;); the
     * claim keeps the assignment once reviewed. Refused (403) to anyone but a steward, (422) for a
     * blank user, and (409) for a claim that is not REVIEW.
     */
    @Transactional
    public Claim assignReview(String sheetId, String user, Long id, String assignee) {
        sheets.lock(sheetId);
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ClaimNotFoundException(sheetId, id));
        String by = user.strip();
        if (roles.roleOf(sheetId, by) != Role.STEWARD) {
            throw new ApprovalException(by + " is not a steward: only a steward can assign a review");
        }
        String to = assignee == null ? "" : assignee.strip();
        if (to.isEmpty()) {
            throw new BlankAssigneeException("A review must be assigned to a user");
        }
        if (claim.getStatus() != ClaimStatus.REVIEW) {
            throw new AssignReviewException("A " + claim.getStatus() + " claim's review cannot be assigned: only a REVIEW one's can");
        }
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, claim.getPersonId()));
        claim.setReviewAssigned(to);
        claims.flush();
        audit.recordOnCommit(record("REVIEW_ASSIGNED", sheetId, user, person, claim) + " user=" + to);
        return claim;
    }

    /** Whether a claim being opened has a due above the review threshold in force on its date (none, or a due of n/a: no). */
    private boolean aboveReviewThreshold(String sheetId, Claim claim, Person person) {
        BigDecimal threshold = sheets.get(sheetId).reviewThresholdOn(claim.getDate());
        BigDecimal due = threshold == null ? null : due(claim, person);
        return due != null && due.compareTo(threshold) > 0;
    }

    /**
     * A steward rejects a PENDING claim with a reason: it goes back to OPEN, bound again by its
     * person's last statement if that statement included it. Refused (403) to a clerk, and (409)
     * for a claim that is not PENDING.
     */
    @Transactional
    public Claim reject(String sheetId, String user, Long id, String reason) {
        sheets.lock(sheetId);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Claim claim = pending(sheetId, id, ClaimStatus.OPEN);
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, claim.getPersonId()));
        requireSteward(sheetId, user.strip(), person, "reject");
        claim.setStatus(ClaimStatus.OPEN);
        claims.flush();
        logStatus(claim, user, person);
        audit.recordOnCommit(record("CLAIM_REJECTED", sheetId, user, person, claim)
                + " reason=" + reason.strip());
        rollup.recordChanges(sheetId, user, before);
        return claim;
    }

    /**
     * A steward moves a DRAFT, OPEN or PENDING claim to another person on the sheet. It keeps its
     * date; an unsettled claim has no number to keep (one numbered before numbers were given at
     * settlement takes the next in its sequence, its old number never given out again); loses any figure a statement bound it to (live again until its new person's
     * next statement), and is listed as its new person's newest claim. Refused (403) to a clerk, and
     * (409) for a SETTLED or VOID claim, one dated in a closed period, a move to the person it is
     * already on, or to a person retired before its date.
     */
    @Transactional
    public Claim reassign(String sheetId, String user, Long id, Long toPersonId) {
        return reassign(sheetId, user, id, toPersonId, false);
    }

    /**
     * Moves a claim as {@link #reassign(String, String, Long, Long)} does; a bulk move ({@code bulk})
     * also takes a claim already on the chosen person, re-listing it as their newest.
     */
    @Transactional
    public Claim reassign(String sheetId, String user, Long id, Long toPersonId, boolean bulk) {
        sheets.lock(sheetId);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ClaimNotFoundException(sheetId, id));
        String by = user.strip();
        roles.requireAllowed(sheetId, by, "reassign");
        if (claim.getStatus() != ClaimStatus.DRAFT && !claim.getStatus().isOpen()) {
            throw new ReassignException("A " + claim.getStatus() + " claim cannot move to another person");
        }
        requireOpenPeriod(sheetId, claim.getDueBy());
        Person from = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, claim.getPersonId()));
        Person to = people.findByIdAndSheetId(toPersonId, sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, toPersonId));
        if (!bulk && from.getId().equals(to.getId())) {
            throw new ReassignException("Claim " + id + " is already " + to.getName() + "'s");
        }
        if (to.retiredAt(claim.getDate())) {
            throw new ReassignException(to.getName() + " is retired"
                    + ": no claim dated " + claim.getDate() + " can move to them");
        }
        claim.moveTo(to.getId(), claims.nextListed());
        claim.unbind();
        if (claim.getNumber() != null) {
            // It takes the next number in its sequence; the old one is kept as former, never given out again.
            claim.renumber(nextNumber(sheetId, claim));
        }
        claims.flush();
        audit.recordOnCommit(record("CLAIM_REASSIGNED", sheetId, user, to, claim)
                + " from=" + from.getName() + " to=" + to.getName());
        rollup.recordChanges(sheetId, user, before);
        return claim;
    }

    /**
     * A steward waives an OPEN or PENDING claim's late charge: it bears none from then on, whatever
     * its overdue state (CLAIM_WAIVED). Refused (403) to anyone but a steward, and (409) for any other
     * status or a claim already waived.
     */
    @Transactional
    public Claim waive(String sheetId, String user, Long id) {
        sheets.lock(sheetId);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ClaimNotFoundException(sheetId, id));
        String by = user.strip();
        if (roles.roleOf(sheetId, by) != Role.STEWARD) {
            throw new ApprovalException(by + " is not a steward: only a steward can waive a late charge");
        }
        if (claim.getStatus() != ClaimStatus.OPEN && claim.getStatus() != ClaimStatus.PENDING) {
            throw new WaiveException("A " + claim.getStatus() + " claim's late charge cannot be waived: only an OPEN or PENDING one's can");
        }
        if (claim.isWaived()) {
            throw new WaiveException("Claim " + id + "'s late charge is already waived");
        }
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, claim.getPersonId()));
        claim.setWaived(true);
        claims.flush();
        audit.recordOnCommit(record("CLAIM_WAIVED", sheetId, user, person, claim));
        rollup.recordChanges(sheetId, user, before);
        return claim;
    }

    /**
     * Holds an OPEN or PENDING claim, or releases it when held (CLAIM_HELD / CLAIM_RELEASED). While
     * held it still counts in every total: a hold is shown and audited only.
     * Refused (409) for any other status.
     */
    @Transactional
    public Claim toggleHold(String sheetId, String user, Long id) {
        sheets.lock(sheetId);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ClaimNotFoundException(sheetId, id));
        if (claim.getStatus() != ClaimStatus.OPEN && claim.getStatus() != ClaimStatus.PENDING) {
            throw new HoldClaimException("A " + claim.getStatus() + " claim cannot be held or released: only an OPEN or PENDING one can");
        }
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, claim.getPersonId()));
        claim.setHeld(!claim.isHeld());
        claims.flush();
        audit.recordOnCommit(record(claim.isHeld() ? "CLAIM_HELD" : "CLAIM_RELEASED", sheetId, user, person, claim));
        rollup.recordChanges(sheetId, user, before);
        return claim;
    }

    /**
     * A steward re-settles a SETTLED claim: its due is frozen again at the figure it would have
     * today as an open claim bound by no statement (today's rates, grades, floor and late charge).
     * Refused (403) to anyone but a steward, and (409) for any other status or a claim dated in a
     * closed period.
     */
    @Transactional
    public Claim resettle(String sheetId, String user, Long id) {
        sheets.lock(sheetId);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ClaimNotFoundException(sheetId, id));
        String by = user.strip();
        if (roles.roleOf(sheetId, by) != Role.STEWARD) {
            throw new ApprovalException(by + " is not a steward: only a steward can re-settle a claim");
        }
        requireOpenPeriod(sheetId, claim.getDueBy());
        if (claim.getStatus() != ClaimStatus.SETTLED) {
            throw new ClaimStatusChangeException(id, claim.getStatus(), ClaimStatus.SETTLED);
        }
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, claim.getPersonId()));
        String old = shownSettledDue(claim);
        BigDecimal figure = liveFigure(claim, person);
        claim.setSettledDue(LateCharge.withChargeAsOpen(claim, figure, sheets.get(sheetId), person.gradeOn(claim.getDate())));
        claims.flush();
        logStatus(claim, by, person);
        audit.recordOnCommit(record("CLAIM_RESETTLED", sheetId, user, person, claim)
                + " old=" + old + " new=" + shownSettledDue(claim));
        watches.notifyWatchers(sheetId, by, person, claim.getNumber());
        rollup.recordChanges(sheetId, user, before);
        return claim;
    }

    /**
     * A steward re-dates an OPEN or PENDING claim. Its due-by stays as it was fixed and a figure a
     * statement bound it to stays bound; its period (that of its due-by) stays as it is; it has no number
     * yet (it takes one when settled). Refused (403) to anyone but a steward, and (409) for any other status, a claim whose
     * due-by is in a closed period, or a new date after its person's retirement.
     */
    @Transactional
    public Claim redate(String sheetId, String user, Long id, LocalDate date) {
        sheets.lock(sheetId);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ClaimNotFoundException(sheetId, id));
        String by = user.strip();
        if (roles.roleOf(sheetId, by) != Role.STEWARD) {
            throw new ApprovalException(by + " is not a steward: only a steward can re-date a claim");
        }
        if (!claim.getStatus().isOpen()) {
            throw new RedateException("A " + claim.getStatus() + " claim cannot be re-dated: only an OPEN or PENDING one can");
        }
        // Its period follows its due-by, which a re-date leaves as it is.
        requireOpenPeriod(sheetId, claim.getDueBy());
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, claim.getPersonId()));
        if (person.retiredAt(date)) {
            throw new RedateException(person.getName() + " is retired"
                    + ": no claim of theirs can be re-dated to " + date);
        }
        LocalDate old = claim.getDate();
        claim.setDate(date);
        claims.flush();
        audit.recordOnCommit(record("CLAIM_REDATED", sheetId, user, person, claim) + " old=" + old + " new=" + date);
        rollup.recordChanges(sheetId, user, before);
        return claim;
    }

    /**
     * A steward sets a DRAFT, OPEN or PENDING claim's due-by directly (CLAIM_DUE_BY_SET ... old=&lt;old
     * due-by&gt; new=&lt;new&gt;). A due-by set this way stays as set: it no longer keeps the terms it was
     * worked out with, so a holiday added later does not move it. Overdue, the late charge, grace and
     * the period the claim belongs to all follow the set date. Refused (403) to anyone but a steward,
     * and (409) for any other status, or when the old or the new due-by is in a closed period.
     */
    @Transactional
    public Claim setDueBy(String sheetId, String user, Long id, LocalDate dueBy) {
        sheets.lock(sheetId);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ClaimNotFoundException(sheetId, id));
        String by = user.strip();
        if (roles.roleOf(sheetId, by) != Role.STEWARD) {
            throw new ApprovalException(by + " is not a steward: only a steward can set a claim's due-by");
        }
        ClaimStatus status = claim.getStatus();
        if (status != ClaimStatus.DRAFT && status != ClaimStatus.OPEN && status != ClaimStatus.PENDING) {
            throw new DueBySetException("A " + status + " claim's due-by cannot be set: only a DRAFT, OPEN or PENDING one's can");
        }
        requireOpenPeriod(sheetId, claim.getDueBy());
        requireOpenPeriod(sheetId, dueBy);
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, claim.getPersonId()));
        LocalDate old = claim.getDueBy();
        claim.setDueBy(dueBy);
        // Set, not worked out from terms: nothing works it out again.
        claim.setTerms(null);
        claims.flush();
        audit.recordOnCommit(record("CLAIM_DUE_BY_SET", sheetId, user, person, claim) + " old=" + old + " new=" + dueBy);
        rollup.recordChanges(sheetId, user, before);
        return claim;
    }

    /**
     * Defers an OPEN claim until {@code until}, a date after the sheet's today: until the sheet's
     * today reaches it the claim counts in no total, is not overdue, cannot be settled and is left
     * unbound by a statement. A claim a statement binds is deferred only once the binding ends (the
     * statement is cancelled, or the next one leaves it unbound): until then it keeps counting and can
     * be settled, and the deferral then applies whatever its status. Refused (409) for a claim that is not OPEN, a date not after today, or
     * a claim dated in a closed period.
     */
    @Transactional
    public Claim defer(String sheetId, String user, Long id, LocalDate until) {
        sheets.lock(sheetId);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ClaimNotFoundException(sheetId, id));
        requireOpenPeriod(sheetId, claim.getDueBy());
        if (claim.getStatus() != ClaimStatus.OPEN) {
            throw new DeferException("A " + claim.getStatus() + " claim cannot be deferred: only an OPEN one can");
        }
        LocalDate today = sheets.today(sheetId);
        if (until == null || (today != null && !until.isAfter(today))) {
            throw new DeferException("A claim can only be deferred to a date after the sheet's today (" + today + ")");
        }
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, claim.getPersonId()));
        // Deferred while a statement binds it: it keeps counting (and can be settled) until the binding ends.
        claim.defer(until, claim.isBound());
        claims.flush();
        audit.recordOnCommit(record("CLAIM_DEFERRED", sheetId, user, person, claim) + " until=" + until);
        rollup.recordChanges(sheetId, user, before);
        return claim;
    }

    /**
     * Splits {@code amount} (above 0.00, below the claim's amount) off an OPEN claim. The claim keeps
     * the rest and loses any figure a statement bound it to; a new OPEN claim takes the split-off
     * amount, the same date and note, no number (it takes one when settled), is opened by {@code user}, has its due-by fixed
     * now from the terms in force on the sheet's today, counted from the date, and names the original's number as split-from.
     * Refused (409) for a claim that is not OPEN, a deferred one, one dated in a closed period or a
     * bad amount, and (403) to a role that may not open a claim.
     */
    @Transactional
    public Claim split(String sheetId, String user, Long id, BigDecimal amount) {
        sheets.lock(sheetId);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ClaimNotFoundException(sheetId, id));
        requireOpenPeriod(sheetId, claim.getDueBy());
        if (claim.getStatus() != ClaimStatus.OPEN) {
            throw new SplitException("A " + claim.getStatus() + " claim cannot be split: only an OPEN one can");
        }
        if (claim.isDeferredOn(sheets.today(sheetId))) {
            throw new SplitException("Claim " + id + " is deferred until " + claim.getDeferredUntil() + ": it cannot be split");
        }
        String by = user.strip();
        roles.requireAllowed(sheetId, by, "open");
        BigDecimal part = money(amount);
        if (part.signum() <= 0 || part.compareTo(claim.getAmount()) >= 0) {
            throw new SplitException("The amount split off must be above 0.00 and below the claim's " + claim.getAmount().toPlainString());
        }
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, claim.getPersonId()));
        claim.setAmount(claim.getAmount().subtract(part));
        claim.unbind();
        Claim fresh = new Claim(sheetId, claim.getPersonId(), part, claim.getDate(), claim.getNote());
        int terms = termsFor(sheetId, person, sheets.today(sheetId));
        fresh.setTerms(terms);
        fresh.setDueBy(holidays.businessDaysAfter(sheetId, claim.getDate(), terms));
        // Made while the period of its own due-by is soft-closed: a late entry.
        fresh.setLateEntry(periods.softClosedOn(sheetId, fresh.getDueBy()));
        fresh.setListed(claims.nextListed());
        fresh.setStatus(ClaimStatus.OPEN);
        // no number until it is settled
        fresh.setOpenedBy(by);
        fresh.setSplitFrom(claim.getNumber());
        // The claim split off carries the original's tags.
        fresh.setTags(claim.getTags());
        Claim created = claims.saveAndFlush(fresh);
        logStatus(created, by, person);
        audit.recordOnCommit(record("CLAIM_SPLIT", sheetId, user, person, claim) + " into=" + (created.getNumber() != null ? created.getNumber() : ""));
        audit.recordOnCommit(record("CLAIM_OPENED", sheetId, user, person, created));
        rollup.recordChanges(sheetId, user, before);
        return created;
    }

    /**
     * Raises a claim's proofs count by one. Refused (409) for a SETTLED or VOID claim, or one dated in
     * a closed period.
     */
    @Transactional
    public Claim addProof(String sheetId, String user, Long id, String kind) {
        sheets.lock(sheetId);
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ClaimNotFoundException(sheetId, id));
        requireOpenPeriod(sheetId, claim.getDueBy());
        if (claim.getStatus() == ClaimStatus.SETTLED || claim.getStatus() == ClaimStatus.VOID
                || claim.getStatus() == ClaimStatus.DELETED) {
            throw new ProofException("A " + claim.getStatus() + " claim cannot take a proof");
        }
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, claim.getPersonId()));
        claim.addProof(kind == null ? ProofKind.RECEIPT : kind);
        claims.flush();
        audit.recordOnCommit(record("CLAIM_PROOF_ADDED", sheetId, user, person, claim) + " proofs=" + claim.getProofs()
                + (kind == null ? "" : " kind=" + kind));
        return claim;
    }

    /**
     * Reminds an OPEN or PENDING claim: writes REMIND and marks the claim reminded on the sheet's
     * today. When the sheet has an escalation gap and the claim's previous reminder was at least that
     * many days before today, and it was never escalated, it is escalated: ESCALATE follows REMIND.
     * Refused (409) for any other status, or a claim already reminded on the sheet's today.
     */
    @Transactional
    public Claim remind(String sheetId, String user, Long id) {
        sheets.lock(sheetId);
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ClaimNotFoundException(sheetId, id));
        if (claim.getStatus() != ClaimStatus.OPEN && claim.getStatus() != ClaimStatus.PENDING) {
            throw new RemindException("A " + claim.getStatus() + " claim cannot be reminded: only an OPEN or PENDING one can");
        }
        LocalDate today = sheets.today(sheetId);
        if (today != null && today.equals(claim.getReminded())) {
            throw new RemindException("Claim " + id + " was already reminded on " + today);
        }
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, claim.getPersonId()));
        LocalDate previous = claim.getReminded();
        Integer gap = sheets.get(sheetId).getEscalateAfter();
        boolean escalate = gap != null && !claim.isEscalated() && previous != null && today != null
                && !previous.plusDays(gap).isAfter(today);
        claim.setReminded(today);
        if (escalate) claim.setEscalated(true);
        claims.flush();
        audit.recordOnCommit(record("REMIND", sheetId, user, person, claim));
        if (escalate) audit.recordOnCommit(record("ESCALATE", sheetId, user, person, claim));
        return claim;
    }

    /**
     * Refuses settling or approving a claim with no proof whose due is above the proof threshold in
     * force on the claim's date for its person's grade on that date (the grade's own when set, else the
     * sheet's; no threshold, or a due of n/a: no proof needed).
     */
    private void requireProof(String sheetId, Claim claim, Person person, String action) {
        Sheet sheet = sheets.get(sheetId);
        List<String> kinds = sheet.proofKindList();
        List<String> missing = kinds.stream().filter(k -> claim.proofsOfKind(k) == 0).toList();
        if (claim.getProofs() > 0 && missing.isEmpty()) {
            return;
        }
        BigDecimal threshold = sheet.proofThresholdFor(person.gradeOn(claim.getDate()), claim.getDate());
        BigDecimal due = threshold == null ? null : due(claim, person);
        if (due != null && due.compareTo(threshold) > 0) {
            throw new ProofRequiredException("Claim " + claim.getId() + " has a due of " + due.toPlainString()
                    + ", above the proof threshold " + threshold.toPlainString() + ": it needs "
                    + (claim.getProofs() == 0 ? "a proof" : "a proof of each kind " + String.join(", ", missing))
                    + " to be " + action);
        }
    }

    /**
     * Refuses opening a claim with an empty note whose due is above the note threshold in force on
     * the claim's date (no threshold, or a due of n/a: no note needed).
     */
    /**
     * Refuses opening a claim whose period (that containing its due-by) caps open claims per person
     * when its person already has that many OPEN or PENDING claims in the period.
     */
    private void requireUnderCap(String sheetId, Claim claim) {
        Period period = periods.findBySheetIdOrderByFromAsc(sheetId).stream()
                .filter(p -> p.contains(claim.getDueBy()))
                .findFirst().orElse(null);
        if (period == null || period.getCap() == null) {
            return;
        }
        long open = claims.findBySheetIdAndPersonIdOrderByIdAsc(sheetId, claim.getPersonId()).stream()
                .filter(c -> !c.getId().equals(claim.getId()) && c.getStatus().isOpen() && period.contains(c.getDueBy()))
                .count();
        if (open >= period.getCap()) {
            throw new ClaimCapException("The period '" + period.getName() + "' caps open claims at "
                    + period.getCap() + " per person: claim " + claim.getId() + " cannot be opened");
        }
    }

    /**
     * Refuses opening a claim when its person already has the sheet's maximum of open claims (OPEN or
     * PENDING) or more; no maximum: no limit.
     */
    private void requireUnderMaxOpen(String sheetId, Claim claim, Person person) {
        Integer max = sheets.get(sheetId).getMaxOpen();
        if (max == null) {
            return;
        }
        long open = claims.findBySheetIdAndPersonIdOrderByIdAsc(sheetId, claim.getPersonId()).stream()
                .filter(c -> !c.getId().equals(claim.getId()) && c.getStatus().isOpen())
                .count();
        if (open >= max) {
            throw new ClaimCapException(person.getName() + " already has " + open
                    + " open claims, the sheet's maximum of " + max + ": claim " + claim.getId() + " cannot be opened");
        }
    }

    private void requireNote(String sheetId, Claim claim, Person person) {
        if (claim.getNote() != null && !claim.getNote().isBlank()) {
            return;
        }
        BigDecimal threshold = sheets.get(sheetId).noteThresholdOn(claim.getDate());
        BigDecimal due = threshold == null ? null : due(claim, person);
        if (due != null && due.compareTo(threshold) > 0) {
            throw new NoteRequiredException("Claim " + claim.getId() + " has a due of " + due.toPlainString()
                    + ", above the note threshold " + threshold.toPlainString() + ": it needs a note to be opened");
        }
    }

    /**
     * Comments on a claim: kept with the user who wrote it and the sheet's today, and written as
     * COMMENT_ADDED ending text=<text>. An empty comment (blank once trimmed) is refused (422).
     */
    @Transactional
    public Claim comment(String sheetId, String user, Long id, String text) {
        sheets.lock(sheetId);
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ClaimNotFoundException(sheetId, id));
        String clean = text == null ? "" : text.strip();
        if (clean.isEmpty()) {
            throw new CommentException("A comment cannot be empty");
        }
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, claim.getPersonId()));
        comments.save(new ClaimComment(sheetId, claim.getId(), user.strip(), sheets.today(sheetId), clean));
        audit.recordOnCommit(record("COMMENT_ADDED", sheetId, user, person, claim) + " text=" + clean);
        return claim;
    }

    /**
     * Adds a line to a DRAFT claim: the claim's amount becomes its lines' quantities times unit
     * amounts added up. Counts as editing the claim. Refused (409) for a claim that is not a DRAFT or
     * whose due-by is in a closed period, (423) while another user has its editor open, and (422) for
     * an empty label or a quantity below 1. Written as CLAIM_LINE_ADDED with the claim's new amount,
     * ending label=<label> qty=<qty> unit=<unit>.
     */
    @Transactional
    public Claim addLine(String sheetId, String user, Long id, String label, int qty, BigDecimal unit) {
        sheets.lock(sheetId);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ClaimNotFoundException(sheetId, id));
        if (claim.getStatus() != ClaimStatus.DRAFT) {
            throw new ClaimNotEditableException(id, claim.getStatus());
        }
        String by = user.strip();
        if (claim.isLockedAgainst(by)) {
            throw new ClaimLockedException(id, claim.getLockedBy());
        }
        requireOpenPeriod(sheetId, claim.getDueBy());
        String clean = label == null ? "" : label.strip();
        if (clean.isEmpty()) {
            throw new ClaimLineException("A line needs a label");
        }
        if (qty < 1) {
            throw new ClaimLineException("A line's quantity is a whole number, at least 1");
        }
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, claim.getPersonId()));
        ClaimLine line = lines.save(new ClaimLine(sheetId, claim.getId(), clean, qty, money(unit)));
        claim.setAmount(linesTotal(lines.findByClaimIdOrderByIdAsc(claim.getId())));
        claim.setEditedBy(by);
        claims.flush();
        audit.recordOnCommit(record("CLAIM_LINE_ADDED", sheetId, user, person, claim)
                + " label=" + line.getLabel() + " qty=" + line.getQty() + " unit=" + line.getUnit().toPlainString());
        rollup.recordChanges(sheetId, user, before);
        return claim;
    }

    /**
     * Shares a claim with another person on the sheet, who holds {@code share} percent (two decimals)
     * of its due. Refused (422) for the claim's own person, a person already holding a share of it, a
     * share not above 0.00 or one taking the claim's shares above 100.00, and for a SETTLED, VOID or
     * DELETED claim; (404) for a person not on the sheet. Written as CLAIM_SHARED naming the claim,
     * ending with=<person> share=<share>, then the figures it moved.
     */
    @Transactional
    public Claim share(String sheetId, String user, Long id, Long personId, BigDecimal share) {
        sheets.lock(sheetId);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ClaimNotFoundException(sheetId, id));
        if (claim.getStatus() == ClaimStatus.SETTLED || claim.getStatus() == ClaimStatus.VOID
                || claim.getStatus() == ClaimStatus.DELETED) {
            throw new ShareException("A " + claim.getStatus() + " claim cannot be shared");
        }
        Person holder = people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, personId));
        if (holder.getId().equals(claim.getPersonId())) {
            throw new ShareException("A claim cannot be shared with its own person");
        }
        BigDecimal pct = money(share);
        if (pct.signum() <= 0) {
            throw new ShareException("A share must be more than 0.00");
        }
        List<ClaimShare> held = shares.findByClaimIdOrderByIdAsc(claim.getId());
        BigDecimal total = pct;
        for (ClaimShare s : held) {
            if (s.getPersonId().equals(holder.getId())) {
                throw new ShareException(holder.getName() + " already holds a share of claim " + id);
            }
            total = total.add(s.getShare());
        }
        if (total.compareTo(new BigDecimal("100.00")) > 0) {
            throw new ShareException("A claim's shares cannot total more than 100.00");
        }
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, claim.getPersonId()));
        shares.saveAndFlush(new ClaimShare(sheetId, claim.getId(), holder.getId(), pct));
        audit.recordOnCommit(record("CLAIM_SHARED", sheetId, user, person, claim)
                + " with=" + holder.getName() + " share=" + pct.toPlainString());
        rollup.recordChanges(sheetId, user, before);
        return claim;
    }

    /** A claim's shares, in the order shared. */
    @Transactional(readOnly = true)
    public List<ClaimShare> shares(Long claimId) {
        return shares.findByClaimIdOrderByIdAsc(claimId);
    }

    /** The names of the people on the sheet, by id. */
    @Transactional(readOnly = true)
    public java.util.Map<Long, String> personNames(String sheetId) {
        java.util.Map<Long, String> names = new java.util.HashMap<>();
        for (Person p : people.findBySheetIdOrderByPositionAscIdAsc(sheetId)) {
            names.put(p.getId(), p.getName());
        }
        return names;
    }

    /** Every share of the sheet's claims, in the order shared. */
    @Transactional(readOnly = true)
    public List<ClaimShare> sheetShares(String sheetId) {
        return shares.findBySheetIdOrderByIdAsc(sheetId);
    }

    /** A claim's lines, in the order added. */
    @Transactional(readOnly = true)
    public List<ClaimLine> lines(Long claimId) {
        return lines.findByClaimIdOrderByIdAsc(claimId);
    }

    /** Every line on the sheet's claims, in the order added. */
    @Transactional(readOnly = true)
    public List<ClaimLine> sheetLines(String sheetId) {
        return lines.findBySheetIdOrderByIdAsc(sheetId);
    }

    private static BigDecimal linesTotal(List<ClaimLine> its) {
        return its.stream().map(ClaimLine::total).reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2, RoundingMode.UNNECESSARY);
    }

    /** A claim's comments, oldest first. */
    @Transactional(readOnly = true)
    public List<ClaimComment> comments(Long claimId) {
        return comments.findByClaimIdOrderByIdAsc(claimId);
    }

    /** Every comment on the sheet, oldest first. */
    @Transactional(readOnly = true)
    public List<ClaimComment> sheetComments(String sheetId) {
        return comments.findBySheetIdOrderByIdAsc(sheetId);
    }

    /** The claim's status log, oldest first. */
    @Transactional(readOnly = true)
    public List<ClaimLogEntry> log(Long claimId) {
        return log.findByClaimIdOrderByIdAsc(claimId);
    }

    /** Every status log line on the sheet, oldest first. */
    @Transactional(readOnly = true)
    public List<ClaimLogEntry> sheetLog(String sheetId) {
        return log.findBySheetIdOrderByIdAsc(sheetId);
    }

    /**
     * Writes the status the claim has just taken to its log: who gave it, the sheet's today, and
     * the claim's due as computed now ("n/a" when it has none).
     */
    private void logStatus(Claim claim, String user, Person person) {
        BigDecimal due = due(claim, person);
        log.save(new ClaimLogEntry(claim.getSheetId(), claim.getId(), claim.getStatus(), user.strip(),
                sheets.today(claim.getSheetId()), due == null ? "n/a" : due.toPlainString()));
    }

    /** How many days after its settlement a SETTLED claim may still be voided. */
    private static final int VOID_SETTLED_DAYS = 7;

    /**
     * Only a steward may void a SETTLED claim, and only within {@value #VOID_SETTLED_DAYS} days of its
     * settlement (the date its status log records it SETTLED) by the sheet's today. The claim keeps its
     * number and its frozen figure, which leaves every total.
     */
    private void requireVoidableSettled(String sheetId, String by, Claim claim) {
        if (roles.roleOf(sheetId, by) != Role.STEWARD) {
            throw new ApprovalException(by + " is not a steward: only a steward can void a settled claim");
        }
        LocalDate settledOn = log.findByClaimIdOrderByIdAsc(claim.getId()).stream()
                .filter(e -> e.getStatus() == ClaimStatus.SETTLED)
                .map(ClaimLogEntry::getOn)
                .filter(d -> d != null)
                .findFirst()
                .orElse(null);
        LocalDate today = sheets.today(sheetId);
        if (settledOn == null || today == null || today.isAfter(settledOn.plusDays(VOID_SETTLED_DAYS))) {
            throw new ClaimStatusChangeException(claim.getId(), ClaimStatus.SETTLED, ClaimStatus.VOID);
        }
    }

    /** The PENDING claim a steward decides on; any other status is refused, as is one in a closed period. */
    private Claim pending(String sheetId, Long id, ClaimStatus next) {
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ClaimNotFoundException(sheetId, id));
        requireOpenPeriod(sheetId, claim.getDueBy());
        if (claim.getStatus() != ClaimStatus.PENDING) {
            throw new ClaimStatusChangeException(id, claim.getStatus(), next);
        }
        return claim;
    }

    /** A steward, or the person's approver, may decide on their PENDING claim. */
    private void requireSteward(String sheetId, String user, Person person, String action) {
        if (user.equals(person.getApprover())) {
            return;
        }
        if (roles.roleOf(sheetId, user) != Role.STEWARD) {
            throw new ApprovalException(user + " is not a steward: only a steward can " + action + " a pending claim");
        }
    }

    private static String shownSettledDue(Claim claim) {
        return claim.getSettledDue() == null ? "n/a" : claim.getSettledDue().toPlainString();
    }

    /**
     * The due a claim shows and totals now: its settled figure, else the figure its person's last
     * statement bound it to, else its rate figure at the person's grade rate in force on its date
     * (not floored: the floor is applied before the late charge, in {@link #due}). None when it has none of these (no rate).
     */
    public BigDecimal figure(Claim claim, Person person) {
        if (claim.getSettledDue() != null) {
            return claim.getSettledDue();
        }
        if (claim.isBound()) {
            return claim.getStatedDue();
        }
        return liveFigure(claim, person);
    }

    /**
     * The claim's live figure, bound by nothing: its due at the person's grade rate in force on its
     * date (as the rates and grades stand now), the rate figure alone: the floor is applied before the late charge, which is worked out on
     * the floored figure (see {@link LateCharge#withCharge}). A forward-only rate saved
     * after the claim was added does not apply to it (see {@link RateRepository#forClaim}). None when
     * the grade has no rate.
     */
    private BigDecimal liveFigure(Claim claim, Person person) {
        var sheet = sheets.get(claim.getSheetId());
        RoundingMode mode = Rounding.modeFor(sheet, Rounding.dateOf(claim, claims));
        return rates.forClaim(claim.getSheetId(), person.gradeOn(claim.getDate()), claim.getDate(),
                        claim.getAddedSeq())
                .map(pct -> Rounding.due(claim.getAmount(), pct, mode))
                .orElse(null);
    }

    /** What applying a candidate rate to a grade would change: how many claims, and by how much in all. */
    public record RatePreview(int count, BigDecimal diff) {}

    /**
     * Previews {@code pct} as {@code grade}'s rate on every date: of the sheet's OPEN and PENDING
     * claims whose person is on that grade on the claim's date, how many would show a different due,
     * and the sum of the differences (new due minus current due). A claim bound by a statement does
     * not change; a settled one is not counted. Nothing is saved.
     */
    @Transactional(readOnly = true)
    public RatePreview previewRate(String sheetId, String grade, BigDecimal pct) {
        Sheet sheet = sheets.get(sheetId);
        java.util.Map<Long, Person> byId = new java.util.HashMap<>();
        for (Person p : people.findBySheetIdOrderByPositionAscIdAsc(sheetId)) {
            byId.put(p.getId(), p);
        }
        int count = 0;
        BigDecimal diff = BigDecimal.ZERO.setScale(2);
        for (Claim claim : claims.findBySheetIdOrderByListedDescIdDesc(sheetId)) {
            if (!claim.getStatus().isOpen() || claim.getSettledDue() != null || claim.isBound()) {
                continue;
            }
            Person person = byId.get(claim.getPersonId());
            if (person == null || !grade.equals(person.gradeOn(claim.getDate()))) {
                continue;
            }
            BigDecimal current = due(claim, person);
            RoundingMode mode = Rounding.modeFor(sheet, Rounding.dateOf(claim, claims));
            BigDecimal figure = Rounding.due(claim.getAmount(), pct, mode);
            BigDecimal next = LateCharge.withCharge(claim, figure, sheet, grade);
            if (current == null || next.compareTo(current) != 0) {
                count++;
                diff = diff.add(next.subtract(current == null ? BigDecimal.ZERO : current));
            }
        }
        return new RatePreview(count, diff.setScale(2, RoundingMode.UNNECESSARY));
    }

    /** The date a claim's rounding follows: its own, or for a correction the corrected claim's. */
    @Transactional(readOnly = true)
    public LocalDate roundsOn(Claim claim) {
        return Rounding.dateOf(claim, claims);
    }

    /**
     * The due a claim shows and totals now: its {@link #figure} raised to at least the floor in force
     * on its date (not for a correction), with the late charge it carries today, worked out on that
     * floored figure, on top (only while OPEN or PENDING and overdue). A settled figure, or one bound by a
     * statement (the due shown then), is frozen as it is. None when it
     * has no figure.
     */
    public BigDecimal due(Claim claim, Person person) {
        BigDecimal figure = figure(claim, person);
        return LateCharge.withCharge(claim, figure, sheets.get(claim.getSheetId()), person.gradeOn(claim.getDate()));
    }

    /**
     * Whether a clerk is settling a claim whose due is above the clerk limit in force for it (its
     * person's grade's in force on the claim's date when one is set, else the sheet's on that date; it then goes
     * PENDING). A steward settles anything; with no limit, or a claim whose due is n/a, a clerk may settle it.
     */
    private boolean aboveClerkLimit(String sheetId, String user, Claim claim, Person person) {
        Sheet sheet = sheets.get(sheetId);
        BigDecimal limit = sheet.clerkLimitFor(person.gradeOn(sheet.getToday()), claim.getDate());
        if (limit == null || roles.roleOf(sheetId, user) == Role.STEWARD) {
            return false;
        }
        BigDecimal due = due(claim, person);
        return due != null && due.compareTo(limit) > 0;
    }

    /**
     * A negative amount is a correction: allowed only when it names, by number, a SETTLED claim of
     * the same person. A claim that is not a correction names none.
     */
    private void requireValidCorrection(String sheetId, Long personId, Long selfId, BigDecimal amount,
                                        String corrects) {
        if (amount.signum() >= 0) {
            if (corrects != null) {
                throw new CorrectionException("Only a claim with a negative amount corrects another");
            }
            return;
        }
        if (corrects == null) {
            throw new CorrectionException("A negative amount must name the settled claim it corrects");
        }
        List<Claim> theirs = claims.findBySheetIdAndPersonIdOrderByIdAsc(sheetId, personId);
        Claim target = theirs.stream()
                .filter(c -> corrects.equals(c.getNumber()) && c.getStatus() == ClaimStatus.SETTLED)
                .findFirst()
                .orElseThrow(() -> new CorrectionException(
                        "Claim number " + corrects + " is not a settled claim of this person"));
        // A correction may not exceed what remains of the claim it corrects: its amount less the
        // corrections already made against it (VOID or DELETED ones, and the claim being edited, left out).
        BigDecimal remaining = target.getAmount();
        for (Claim c : theirs) {
            if (corrects.equals(c.getCorrects()) && !c.getId().equals(selfId)
                    && c.getStatus() != ClaimStatus.VOID && c.getStatus() != ClaimStatus.DELETED) {
                remaining = remaining.subtract(c.getAmount().abs());
            }
        }
        if (money(amount).abs().compareTo(remaining) > 0) {
            throw new CorrectionException("A correction of " + money(amount).abs().toPlainString()
                    + " exceeds the " + remaining.max(BigDecimal.ZERO).toPlainString()
                    + " that remains of claim " + corrects);
        }
    }

    /**
     * Gives a claim being settled (or approved) the next number in its sequence, placed by its
     * due-by as it stands now; a claim already numbered (numbered before numbers were given at
     * settlement) keeps its number.
     */
    private void numberOnSettle(String sheetId, Claim claim) {
        if (claim.getNumber() == null) {
            claim.setNumber(nextNumber(sheetId, claim));
        }
    }

    /**
     * The number a claim being settled takes. While the sheet's period numbering is on and its today
     * is on or after the from-date, the claim is numbered within the period containing its due-by
     * ({@code <period name>-<n>}, from 1 in each period), or {@code X-<n>} when no period does;
     * otherwise it takes the next sheet-wide number in the fiscal year of its due-by
     * ({@code FY<yyyy>-<n>}, from 1 in each fiscal year, shared across the sheet's tree). The sheet
     * is locked by the caller.
     */
    public String nextNumber(String sheetId, Claim claim) {
        Sheet sheet = sheets.get(sheetId);
        if (!sheet.periodNumberingOn()) {
            int year = sheet.fiscalYearOf(claim.getDueBy());
            return "FY" + year + "-" + sheets.takeClaimNumber(sheetId, year);
        }
        String prefix = periodPrefix(sheetId, claim.getDueBy());
        long last = claims.findBySheetIdOrderByListedDescIdDesc(sheetId).stream()
                .flatMap(c -> java.util.stream.Stream.concat(
                        java.util.stream.Stream.ofNullable(c.getNumber()), c.getFormerNumbers().stream()))
                .filter(n -> n != null && n.startsWith(prefix))
                .map(n -> n.substring(prefix.length()))
                .filter(n -> !n.isEmpty() && n.chars().allMatch(Character::isDigit))
                .mapToLong(Long::parseLong)
                .max()
                .orElse(0);
        return prefix + (last + 1);
    }

    /** The prefix of the numbers within the period containing {@code date}: {@code <period name>-}, or {@code X-} when none does. */
    private String periodPrefix(String sheetId, LocalDate date) {
        return periods.findBySheetIdOrderByFromAsc(sheetId).stream()
                .filter(p -> p.contains(date))
                .map(Period::getName)
                .findFirst()
                .orElse(NO_PERIOD) + "-";
    }

    /** The prefix of a claim numbered within no period. */
    private static final String NO_PERIOD = "X";

    /** A claim number as typed: trimmed, a sheet-wide number without leading zeros; none when blank. */
    private static String cleanNumber(String number) {
        if (number == null || number.isBlank()) {
            return null;
        }
        String n = number.strip();
        if (n.chars().allMatch(Character::isDigit)) {
            try {
                return String.valueOf(Long.parseLong(n));
            } catch (NumberFormatException tooLong) {
                return n;
            }
        }
        return n;
    }

    /** Refuses a change to a claim whose due-by falls inside a closed period (the claim's period). */
    private void requireOpenPeriod(String sheetId, LocalDate dueBy) {
        if (periods.closedOn(sheetId, dueBy)) {
            throw new ClosedPeriodException("No claim due by " + dueBy + " can change: its period is closed");
        }
    }

    /** Refuses a claim dated after its person's retirement date, or within a past retirement. */
    private static void requireNotRetired(Person person, LocalDate date) {
        if (person.retiredAt(date)) {
            throw new RetiredPersonException(person.getName() + " is retired"
                    + ": no claim dated " + date + " can be added");
        }
    }

    /** An external reference as typed: trimmed; none when blank. */
    /** The tags in {@code text}: comma-separated, each trimmed and lower-cased, blanks and repeats dropped, sorted. */
    public static List<String> cleanTags(String text) {
        if (text == null) return List.of();
        return java.util.Arrays.stream(text.split(","))
                .map(t -> t.strip().toLowerCase(java.util.Locale.ROOT))
                .filter(t -> !t.isEmpty())
                .distinct().sorted().toList();
    }

    /** Keeps every tag in {@code tags} among those ever used on the sheet. */
    private void useTags(String sheetId, List<String> tags) {
        for (String t : tags) {
            if (!sheetTags.existsBySheetIdAndTag(sheetId, t)) {
                sheetTags.save(new SheetTag(sheetId, t));
            }
        }
    }

    /** Every tag ever used on the sheet's claims, in order. */
    @Transactional(readOnly = true)
    public List<String> tagsUsed(String sheetId) {
        sheets.get(sheetId);
        return sheetTags.findBySheetIdOrderByTagAsc(sheetId).stream().map(SheetTag::getTag).toList();
    }

    private static String cleanRef(String ref) {
        return ref == null || ref.isBlank() ? null : ref.strip();
    }

    /** Refuses a reference another claim on the sheet (other than {@code self}) already uses, without regard to case. */
    private void requireUniqueRef(String sheetId, Long self, String ref) {
        if (ref == null) {
            return;
        }
        claims.flush();
        if (claims.findBySheetIdAndRefIgnoreCase(sheetId, ref).stream().anyMatch(c -> !c.getId().equals(self))) {
            throw new DuplicateRefException(ref);
        }
    }

    /** An audit line: the amount as the screen shows it (two decimals), the date as yyyy-mm-dd. */
    private static String record(String event, String sheetId, String user, Person person, Claim claim) {
        return event + " sheet=" + sheetId + " by=" + user.strip()
                + " person=" + person.getName()
                + " amount=" + claim.getAmount().toPlainString()
                + " date=" + claim.getDate()
                + (claim.getNumber() != null ? " number=" + claim.getNumber() : "");
    }

    private LocalDate dateOrToday(String sheetId, LocalDate date) {
        return date != null ? date : sheets.today(sheetId);
    }

    /** The amount at two decimals; validation has already refused more than two. */
    private static BigDecimal money(BigDecimal amount) {
        return amount.setScale(2, RoundingMode.UNNECESSARY);
    }

    private static String clean(String note) {
        return note == null ? "" : note.strip();
    }

    /**
     * The terms a claim's due-by is fixed with: the person's own terms in force on {@code on} (the day the claim
     * is created, the sheet's today then), else those of the grade they had that day, else the sheet's that day. The due-by is the terms-th business day after its date, weekends and the
     * sheet's holidays (those on it now) skipped.
     */
    private int termsFor(String sheetId, Person person, LocalDate on) {
        Integer own = person.termsOn(on);
        return own != null ? own : sheets.get(sheetId).termsFor(person.gradeOn(on), on);
    }
}
