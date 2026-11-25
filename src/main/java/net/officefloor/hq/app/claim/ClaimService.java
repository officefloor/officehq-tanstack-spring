package net.officefloor.hq.app.claim;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.holiday.HolidayService;
import net.officefloor.hq.app.voidreason.VoidReasonService;
import net.officefloor.hq.app.period.PeriodService;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.person.PersonWatch;
import net.officefloor.hq.app.person.PersonWatchRepository;
import net.officefloor.hq.app.rate.Rate;
import net.officefloor.hq.app.rate.RateChain;
import net.officefloor.hq.app.rate.RateRepository;
import net.officefloor.hq.app.role.RoleService;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class ClaimService {

    private final ClaimRepository claims;
    private final PersonRepository people;
    private final RateRepository rates;
    private final RateChain rateChain;
    private final SheetService sheets;
    private final Audit audit;
    private final RollupService rollup;
    private final PeriodService periods;
    private final RoleService roles;
    private final ClaimLogRepository logs;
    private final PersonWatchRepository watches;
    private final HolidayService holidays;
    private final SheetTagRepository sheetTags;
    private final VoidReasonService voidReasons;
    private final ClaimCommentRepository comments;
    private final ClaimLineRepository lines;

    public ClaimService(ClaimRepository claims, PersonRepository people, RateRepository rates, RateChain rateChain, SheetService sheets,
            Audit audit, RollupService rollup, PeriodService periods, RoleService roles, ClaimLogRepository logs,
            PersonWatchRepository watches, HolidayService holidays, SheetTagRepository sheetTags,
            VoidReasonService voidReasons, ClaimCommentRepository comments, ClaimLineRepository lines) {
        this.lines = lines;
        this.comments = comments;
        this.voidReasons = voidReasons;
        this.sheetTags = sheetTags;
        this.holidays = holidays;
        this.watches = watches;
        this.logs = logs;
        this.roles = roles;
        this.periods = periods;
        this.claims = claims;
        this.people = people;
        this.rates = rates;
        this.rateChain = rateChain;
        this.sheets = sheets;
        this.audit = audit;
        this.rollup = rollup;
    }

    @Transactional
    public List<Claim> list(String sheetId, String user) {
        sheets.load(sheetId, user);
        return claims.findBySheetIdOrderByListOrderDesc(sheetId);
    }

    /** The claim's timeline: the audit lines about it, newest first, as the file holds them. A
     *  numbered claim: the lines carrying its number. A claim with no number: the lines naming its
     *  person, amount and date together (and carrying no number). It writes nothing. */
    @Transactional(readOnly = true)
    public List<String> timeline(String sheetId, String user, long id) {
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        return audit.linesForClaim(sheetId, claim.getNumber(), person.getName(),
                claim.getAmount().setScale(2).toPlainString(), claim.getDate().toString());
    }

    /** Claims in list order: their people in list order (by position), each person's claims newest
     *  first (as the list shows them). */
    @Transactional
    public java.util.Comparator<Claim> listOrder(String sheetId) {
        java.util.Map<Long, Integer> place = new java.util.HashMap<>();
        for (Person p : people.findBySheetIdOrderByPositionAscIdAsc(sheetId)) {
            place.put(p.getId(), place.size());
        }
        return java.util.Comparator.<Claim, Integer>comparing(c -> place.getOrDefault(c.getPersonId(), Integer.MAX_VALUE))
                .thenComparing(Claim::getPersonId)
                .thenComparing(Claim::getListOrder, java.util.Comparator.nullsLast(java.util.Comparator.reverseOrder()))
                .thenComparing(Claim::getId, java.util.Comparator.reverseOrder());
    }

    /** Adds a claim for a person on the sheet; a blank date takes the entry date (when set) or the sheet's today. */
    @Transactional
    public Claim add(String sheetId, String user, long personId, BigDecimal amount, LocalDate date, String note) {
        return add(sheetId, user, personId, amount, date, note, null);
    }

    /** Adds a claim; a negative amount is a correction of the named SETTLED claim of the person. */
    @Transactional
    public Claim add(String sheetId, String user, long personId, BigDecimal amount, LocalDate date, String note,
            String corrects) {
        return add(sheetId, user, personId, amount, date, note, corrects, null);
    }

    /** Adds a claim with an external reference (trimmed; blank is none), refusing (409) one already
     *  used on the sheet, ignoring case. */
    @Transactional
    public Claim add(String sheetId, String user, long personId, BigDecimal amount, LocalDate date, String note,
            String corrects, String ref) {
        return add(sheetId, user, personId, amount, date, note, corrects, ref, null);
    }

    /** Adds a claim with tags (comma separated; each trimmed and lower-cased, repeats dropped). */
    @Transactional
    public Claim add(String sheetId, String user, long personId, BigDecimal amount, LocalDate date, String note,
            String corrects, String ref, String tags) {
        corrects = correctsKey(corrects);
        ref = refKey(ref);
        tags = tagsKey(tags);
        Sheet sheet = sheets.lock(sheetId, user);
        // A blank date takes the entry date while one is set, else the sheet's today.
        LocalDate today = sheet.defaultClaimDate();
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Person person = people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        // A claim belongs to the period containing its due-by: the terms-th business day after its date,
        // by the terms in force on the day it is created (the sheet's today).
        LocalDate claimDate = date != null ? date : today;
        int fixedTerms = termsFor(sheet, person, sheet.getToday());
        LocalDate fixedDueBy = holidays.businessDayAfter(sheetId, claimDate, fixedTerms);
        periods.requireOpenOn(sheetId, fixedDueBy);
        requireNotRetiredOn(person, claimDate);
        requireCorrects(sheetId, personId, amount, corrects, null);
        if (ref != null && claims.existsBySheetIdAndRefIgnoreCase(sheetId, ref)) {
            throw refUsed(ref);
        }
        Claim claim = new Claim(sheetId, personId, scaled(amount), claimDate, note(note));
        claim.setRef(ref);
        claim.setTags(tags);
        // The due-by is fixed now, from the terms in force on the day the claim is created.
        claim.setDueBy(fixedDueBy);
        claim.setTerms(fixedTerms);
        claim.setCorrects(corrects);
        // Added while its period (by its due-by) is soft-closed: a late entry.
        claim.setLateEntry(periods.softClosedOn(sheetId, claim.getDueBy()));
        // The caller holds the sheet row locked, so list orders do not clash.
        claim.setListOrder(claims.maxListOrder(sheetId) + 1);
        Claim saved = claims.saveAndFlush(claim);
        saved.setAddedSeq(saved.getId());
        recordTagsUsed(sheetId, tags);
        log(sheet, user, saved);
        audit.recordChange(entry("CLAIM_ADDED", sheetId, user, person, saved)
                + (saved.getRef() == null ? "" : " ref=" + saved.getRef())
                + (saved.getTags().isEmpty() ? "" : " tags=" + saved.getTags()));
        if (saved.isLateEntry()) {
            audit.recordChange(entry("LATE_ENTRY", sheetId, user, person, saved));
        }
        rollup.recordMoves(sheetId, user, before);
        return saved;
    }

    /** Changes a draft claim's amount, date and note, refusing (409) any other claim; a blank date
     *  takes the sheet's today. */
    @Transactional
    public Claim update(String sheetId, String user, long id, BigDecimal amount, LocalDate date, String note,
            String corrects, String ref) {
        return update(sheetId, user, id, amount, date, note, corrects, ref, null);
    }

    /** Changes a draft claim, its tags included (null leaves its tags as they are). */
    @Transactional
    public Claim update(String sheetId, String user, long id, BigDecimal amount, LocalDate date, String note,
            String corrects, String ref, String tags) {
        corrects = correctsKey(corrects);
        ref = refKey(ref);
        LocalDate today = sheets.lock(sheetId, user).defaultClaimDate();
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        // Only a draft may be edited: to change an open claim, void it and add a new one.
        if (claim.getStatus() != ClaimStatus.DRAFT) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a " + claim.getStatus() + " claim cannot be edited");
        }
        // Another user's open editor holds the claim locked.
        requireNotLockedByOther(claim, user);
        // Its period (by its due-by, which an edit leaves as it is) may not be closed.
        periods.requireOpenOn(sheetId, claim.getDueBy());
        requireNotRetiredOn(people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person")),
                date != null ? date : today);
        requireCorrects(sheetId, claim.getPersonId(), amount, corrects, claim.getId());
        // A claim with lines has their total as its amount: an edit may not type another.
        List<ClaimLine> claimLines = lines.findBySheetIdAndClaimIdOrderByIdAsc(sheetId, claim.getId());
        if (!claimLines.isEmpty() && (amount == null || linesTotal(claimLines).compareTo(amount) != 0)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a claim with lines has their total as its amount");
        }
        if (ref != null && claims.existsBySheetIdAndRefIgnoreCaseAndIdNot(sheetId, ref, claim.getId())) {
            throw refUsed(ref);
        }
        claim.setAmount(scaled(amount));
        claim.setRef(ref);
        if (tags != null) {
            claim.setTags(tagsKey(tags));
            recordTagsUsed(sheetId, claim.getTags());
        }
        claim.setCorrects(corrects);
        claim.setDate(date != null ? date : today);
        claim.setNote(note(note));
        // Saving the editor releases its lock.
        claim.setLockedBy(null);
        // Four eyes: the last editor may not settle or approve it.
        claim.setEditedBy(user);
        Claim saved = claims.saveAndFlush(claim);
        Person person = people.findByIdAndSheetId(saved.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        audit.recordChange(entry("CLAIM_EDITED", sheetId, user, person, saved));
        rollup.recordMoves(sheetId, user, before);
        return saved;
    }

    /** Opens a claim's editor for the user: locks the claim against other users' edits until the
     *  editor is saved or cancelled, or the sheet's today changes. Refuses (409) a claim that cannot be
     *  edited (not a DRAFT, or dated in a closed period), which takes no lock, and one another user's
     *  editor holds locked. The user's editor on another claim of the same person is closed (its
     *  lock released), as the person has one claim form. Nothing is audited. */
    @Transactional
    public Claim lockForEdit(String sheetId, String user, long id) {
        sheets.lock(sheetId, user);
        Claim claim = claims.findForUpdate(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        if (claim.getStatus() != ClaimStatus.DRAFT) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a " + claim.getStatus() + " claim cannot be edited");
        }
        periods.requireOpenOn(sheetId, claim.getDueBy());
        requireNotLockedByOther(claim, user);
        claims.releaseOtherLocks(sheetId, claim.getPersonId(), user, claim.getId());
        Claim locked = claims.findForUpdate(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        locked.setLockedBy(user);
        return claims.saveAndFlush(locked);
    }

    /** Cancels the user's editor on a claim: releases the lock when the user holds it (another
     *  user's lock is left as it is). Nothing is audited. */
    @Transactional
    public Claim unlockForEdit(String sheetId, String user, long id) {
        sheets.lock(sheetId, user);
        Claim claim = claims.findForUpdate(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        if (user.equals(claim.getLockedBy())) {
            claim.setLockedBy(null);
            claim = claims.saveAndFlush(claim);
        }
        return claim;
    }

    /** A new today releases every claim lock on the sheet. */
    @org.springframework.context.event.EventListener
    @Transactional
    public void onTodayChanged(SheetService.TodayChanged changed) {
        claims.releaseLocks(changed.sheetId());
    }

    /** Refuses (409) a change to a claim another user's open editor holds locked. */
    private static void requireNotLockedByOther(Claim claim, String user) {
        if (claim.getLockedBy() != null && !claim.getLockedBy().equals(user)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "the claim is being edited by " + claim.getLockedBy());
        }
    }

    /** Makes the claims a bulk settle settled (to SETTLED or PENDING) the sheet's next settle batch
     *  (each SETTLED one numbered as it was settled); nothing when there are none. Returns the batch number (0 for none). */
    @Transactional
    public long markSettleBatch(String sheetId, String user, java.util.Collection<Long> ids) {
        if (ids.isEmpty()) {
            return 0;
        }
        Sheet sheet = sheets.lock(sheetId, user);
        long batch = sheet.nextSettleBatch();
        for (Long id : ids) {
            claims.findForUpdate(id, sheetId).ifPresent(c -> c.setSettleBatch(batch));
        }
        return batch;
    }

    /** Moves a claim to the given status, refusing (409) a change its current status does not allow,
     *  a user whose role the permission matrix does not allow the change (open, settle or void),
     *  and refusing the user who opened or last edited a claim to settle it. */
    @Transactional
    public Claim changeStatus(String sheetId, String user, long id, ClaimStatus next) {
        return changeStatus(sheetId, user, id, next, null);
    }

    /** As {@link #changeStatus(String, String, long, ClaimStatus)}; a void takes the reason given
     *  (null for none), which while the sheet's list of void reasons is not empty must be one on it. */
    @Transactional
    public Claim changeStatus(String sheetId, String user, long id, ClaimStatus next, String voidReason) {
        return changeStatus(sheetId, user, id, next, voidReason, false);
    }

    /** As {@link #changeStatus(String, String, long, ClaimStatus, String)}; when {@code judgedElsewhere}
     *  the four-eyes rules and the proof rule were already judged on another claim (a part-settle's
     *  original) and are not judged again on this one. */
    private Claim changeStatus(String sheetId, String user, long id, ClaimStatus next, String voidReason,
            boolean judgedElsewhere) {
        return changeStatus(sheetId, user, id, next, voidReason, judgedElsewhere, null, null);
    }

    /** A claim's due as it stood on a date: {@code due} is null when n/a then. */
    public record DueThen(BigDecimal due) {}

    /** The claim's due as settling would freeze it, on the sheet as it now stands in the store (called
     *  on the sheet rebuilt as of a date); null when the sheet has no such claim (or only a deleted one). */
    @Transactional
    public DueThen dueThen(String sheetId, long id) {
        Sheet sheet = sheets.load(sheetId, "-");
        Claim claim = claims.findByIdAndSheetId(id, sheetId).orElse(null);
        if (claim == null || claim.getStatus() == ClaimStatus.DELETED) {
            return null;
        }
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId).orElse(null);
        if (person == null) {
            return null;
        }
        return new DueThen(dueNow(sheet, person, claim, true));
    }

    /** Settles a claim as of a date on or before the sheet's today, freezing {@code then}: its due as
     *  it stood at the end of that date (worked out by the caller on the sheet as of the date). */
    @Transactional
    public Claim settleAsOf(String sheetId, String user, long id, LocalDate on, DueThen then) {
        return changeStatus(sheetId, user, id, ClaimStatus.SETTLED, null, false, on, then);
    }

    private Claim changeStatus(String sheetId, String user, long id, ClaimStatus next, String voidReason,
            boolean judgedElsewhere, LocalDate settleOn, DueThen dueThen) {
        Sheet sheet = sheets.lock(sheetId, user);
        if (settleOn != null && settleOn.isAfter(sheet.getToday())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a claim cannot be settled as of a date after the sheet's today");
        }
        if (settleOn != null && dueThen == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the claim did not exist on " + settleOn);
        }
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Claim claim = claims.findForUpdate(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        periods.requireOpenOn(sheetId, claim.getDueBy());
        if (!claim.getStatus().canBecome(next)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a " + claim.getStatus() + " claim cannot become " + next);
        }
        // The sheet's permission matrix says which roles may open, settle (or leave PENDING) and void.
        roles.requireAllowed(sheet, user, switch (next) {
            case OPEN -> "open";
            case SETTLED, PENDING -> "settle";
            case VOID -> "void";
            case DRAFT, DELETED, REVIEW -> throw new IllegalStateException();
        });
        // While the person's flag is in force (the sheet's today on or before its until-date), only a
        // steward may open their claim.
        if (next == ClaimStatus.OPEN && !roles.isSteward(sheetId, user)
                && people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                        .map(p -> p.isFlaggedOn(sheet.getToday())).orElse(false)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the person is flagged: only a steward may open their claim");
        }
        // A SETTLED claim is voided only by a steward, within 7 days of its settlement (by the sheet's
        // today, against the status log's last SETTLED date); its frozen figure leaves every total.
        boolean reversing = next == ClaimStatus.VOID && claim.getStatus() == ClaimStatus.SETTLED;
        if (reversing) {
            requireVoidableSettled(sheet, user, claim);
        }
        // While the sheet has void reasons, a void needs one from its list.
        String reason = next == ClaimStatus.VOID ? voidReasons.requireVoidReason(sheetId, voidReason) : null;
        // Four eyes: the user who opened a claim may not settle it.
        if (next == ClaimStatus.SETTLED && !judgedElsewhere && user.equals(claim.getOpenedBy())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the user who opened a claim cannot settle it");
        }
        // Four eyes: nor may the user who last edited it.
        if (next == ClaimStatus.SETTLED && !judgedElsewhere && user.equals(claim.getEditedBy())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the user who last edited a claim cannot settle it");
        }
        // A deferred claim cannot be settled until the sheet's today reaches its deferred-until date.
        if (next == ClaimStatus.SETTLED && claim.isDeferredOn(sheet.getToday())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "the claim is deferred until " + claim.getDeferredUntil());
        }
        // A claim whose due on opening is above the note threshold in force on its date needs a note.
        if (next == ClaimStatus.OPEN) {
            requireNote(sheet, claim);
        }
        // A period with a cap refuses opening a person's claim in it once they have that many OPEN or PENDING there.
        if (next == ClaimStatus.OPEN) {
            periods.requireUnderCap(sheetId, claim.getPersonId(), claim.getDueBy(), (personId, from, to) ->
                    claims.countDueBetween(sheetId, personId, java.util.List.of(ClaimStatus.OPEN, ClaimStatus.PENDING), from, to));
        }
        // The sheet's maximum of open claims per person refuses opening one once the person has that
        // many OPEN or PENDING claims.
        if (next == ClaimStatus.OPEN && sheet.getMaxOpen() != null
                && claims.countBySheetIdAndPersonIdAndStatusIn(sheetId, claim.getPersonId(),
                        java.util.List.of(ClaimStatus.OPEN, ClaimStatus.PENDING)) >= sheet.getMaxOpen()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "the person already has " + sheet.getMaxOpen() + " open claims");
        }
        // A claim whose due on opening is above the review threshold in force on its date goes to
        // REVIEW instead, without a number, until a steward reviews it.
        if (next == ClaimStatus.OPEN && aboveReviewThreshold(sheet, claim)) {
            next = ClaimStatus.REVIEW;
        }
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        // Settling fixes the due at the rate, for the grade in force on the claim's date, in force on the claim's date; with no such
        // rate it stays live (n/a). A claim bound by a statement fixes the figure it was bound to.
        // The late charge the claim has on the sheet's today is frozen in with it.
        // Settled as of a date, the figure frozen is its due as it stood at the end of that date.
        BigDecimal settledDue = next != ClaimStatus.SETTLED ? null
                : dueThen != null ? dueThen.due() : dueNow(sheet, person, claim, true);
        // A claim above the proof threshold needs a proof before it is settled (before the clerk limit).
        if (next == ClaimStatus.SETTLED && !judgedElsewhere) {
            requireProof(sheet, person, claim, settledDue);
        }
        // A clerk settles outright only a claim whose due is within the sheet's clerk limit; above it
        // the claim goes to PENDING for a steward to approve.
        if (next == ClaimStatus.SETTLED && !roles.maySettle(sheet, user, settledDue, person.gradeOn(sheet.getToday()), claim.getDate())) {
            next = ClaimStatus.PENDING;
            settledDue = null;
        }
        // A claim takes its number when it is settled (an OPEN, PENDING or REVIEW claim has none);
        // a claim numbered already keeps it, and a voided claim keeps the number it has (numbers are
        // never reused). The number goes on its audit line.
        String number = next == ClaimStatus.SETTLED && claim.getNumber() == null
                ? nextNumber(sheet, user, claim.getDueBy()) : claim.getNumber();
        claim.setStatus(next);
        claim.setNumber(number);
        if (next == ClaimStatus.OPEN || next == ClaimStatus.REVIEW) {
            claim.setOpenedBy(user);
        }
        if (next == ClaimStatus.SETTLED) {
            claim.setSettledDue(settledDue);
        }
        if (next == ClaimStatus.VOID) {
            claim.setVoidReason(reason);
        }
        if (next == ClaimStatus.REVIEW) {
            claim.setReviewOn(sheet.getToday());
        }
        if (next == ClaimStatus.PENDING) {
            claim.setPendingOn(sheet.getToday());
        }
        Claim saved = claims.saveAndFlush(claim);
        log(sheet, user, saved);
        String event = switch (next) {
            case OPEN -> "CLAIM_OPENED";
            case PENDING -> "CLAIM_PENDING";
            case SETTLED -> "CLAIM_SETTLED";
            case VOID -> "CLAIM_VOIDED";
            case REVIEW -> "CLAIM_REVIEW";
            case DRAFT, DELETED -> throw new IllegalStateException();
        };
        String due = next == ClaimStatus.SETTLED ? " due=" + showDue(saved.getSettledDue())
                : reversing ? " reversed=" + showDue(saved.getSettledDue()) : "";
        audit.recordChange(entry(event, sheetId, user, person, saved) + (number != null ? " number=" + number : "") + due
                + (reason != null ? " reason=" + reason : "")
                + (next == ClaimStatus.SETTLED && settleOn != null ? " on=" + settleOn : ""));
        if (next == ClaimStatus.SETTLED) {
            notifyWatchers(sheetId, user, person, saved);
        }
        rollup.recordMoves(sheetId, user, before);
        return saved;
    }

    /** Whether the claim's due as an open claim is above the sheet's review threshold in force on
     *  its date (a due of n/a, or no threshold, is not). */
    private boolean aboveReviewThreshold(Sheet sheet, Claim claim) {
        BigDecimal threshold = sheet.reviewThresholdOn(claim.getDate());
        if (threshold == null) {
            return false;
        }
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheet.getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        BigDecimal due = dueNow(sheet, person, claim, true, true);
        return due != null && due.compareTo(threshold) > 0;
    }

    /** A steward reviews a REVIEW claim: it becomes OPEN (still without a number), keeping who
     *  opened it. Refuses (409) a claim not in REVIEW, a user who is not a steward, and a claim due by
     *  a day in a closed period. */
    @Transactional
    public Claim review(String sheetId, String user, long id) {
        Sheet sheet = sheets.lock(sheetId, user);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Claim claim = claims.findForUpdate(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        periods.requireOpenOn(sheetId, claim.getDueBy());
        if (claim.getStatus() != ClaimStatus.REVIEW) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a " + claim.getStatus() + " claim cannot be reviewed");
        }
        if (!roles.isSteward(sheetId, user)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "only a steward can review a claim");
        }
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        audit.recordChange(entry("CLAIM_REVIEWED", sheetId, user, person, claim));
        claim.setStatus(ClaimStatus.OPEN);
        Claim saved = claims.saveAndFlush(claim);
        log(sheet, user, saved);
        audit.recordChange(entry("CLAIM_OPENED", sheetId, user, person, saved) + numbered(saved));
        rollup.recordMoves(sheetId, user, before);
        return saved;
    }

    /** Deletes a DRAFT claim: it becomes DELETED and counts nowhere. Refuses (409) a claim in any
     *  other status, one dated in a closed period (by its due-by) and one another user's editor
     *  holds locked. */
    @Transactional
    public Claim delete(String sheetId, String user, long id) {
        Sheet sheet = sheets.lock(sheetId, user);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Claim claim = claims.findForUpdate(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        if (claim.getStatus() != ClaimStatus.DRAFT) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a " + claim.getStatus() + " claim cannot be deleted");
        }
        periods.requireOpenOn(sheetId, claim.getDueBy());
        requireNotLockedByOther(claim, user);
        claim.setStatus(ClaimStatus.DELETED);
        claim.setLockedBy(null);
        Claim saved = claims.saveAndFlush(claim);
        log(sheet, user, saved);
        Person person = people.findByIdAndSheetId(saved.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        audit.recordChange(entry("CLAIM_DELETED", sheetId, user, person, saved));
        rollup.recordMoves(sheetId, user, before);
        return saved;
    }

    /** Restores a DELETED claim to a DRAFT, on the same sheet's today it was deleted (by its status
     *  log's last DELETED line). Refuses (409) a claim that is not DELETED, a later day, and a claim
     *  dated in a closed period. */
    @Transactional
    public Claim restore(String sheetId, String user, long id) {
        Sheet sheet = sheets.lock(sheetId, user);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Claim claim = claims.findForUpdate(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        if (claim.getStatus() != ClaimStatus.DELETED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a " + claim.getStatus() + " claim cannot be restored");
        }
        periods.requireOpenOn(sheetId, claim.getDueBy());
        LocalDate deletedOn = null;
        for (ClaimLog l : logs.findBySheetIdAndClaimIdOrderByIdAsc(sheetId, claim.getId())) {
            if (l.getStatus() == ClaimStatus.DELETED) {
                deletedOn = l.getChangedOn();
            }
        }
        if (deletedOn == null || !deletedOn.equals(sheet.getToday())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a claim can be restored only on the day it was deleted");
        }
        claim.setStatus(ClaimStatus.DRAFT);
        Claim saved = claims.saveAndFlush(claim);
        log(sheet, user, saved);
        Person person = people.findByIdAndSheetId(saved.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        audit.recordChange(entry("CLAIM_RESTORED", sheetId, user, person, saved));
        rollup.recordMoves(sheetId, user, before);
        return saved;
    }

    /** Days after its settlement within which a steward may still void a SETTLED claim. */
    private static final int VOID_SETTLED_DAYS = 7;

    /** Refuses (409) voiding a SETTLED claim by anyone but a steward, or more than
     *  {@value #VOID_SETTLED_DAYS} days after the date its status log last shows it SETTLED. */
    private void requireVoidableSettled(Sheet sheet, String user, Claim claim) {
        if (!roles.isSteward(sheet.getId(), user)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "only a steward may void a SETTLED claim");
        }
        LocalDate settledOn = null;
        for (ClaimLog l : logs.findBySheetIdAndClaimIdOrderByIdAsc(sheet.getId(), claim.getId())) {
            if (l.getStatus() == ClaimStatus.SETTLED) {
                settledOn = l.getChangedOn();
            }
        }
        LocalDate today = sheet.getToday();
        if (settledOn == null || today == null || today.isAfter(settledOn.plusDays(VOID_SETTLED_DAYS))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a SETTLED claim can be voided only within " + VOID_SETTLED_DAYS + " days of its settlement");
        }
    }

    /** One NOTIFY line per user watching the person, in the order they started watching, for a
     *  claim of theirs just settled, approved or re-settled. */
    private void notifyWatchers(String sheetId, String user, Person person, Claim claim) {
        for (PersonWatch w : watches.findByPersonIdOrderByIdAsc(person.getId())) {
            audit.recordChange("NOTIFY sheet=" + sheetId + " by=" + user + " user=" + w.getUserName()
                    + " person=" + person.getName() + " number=" + claim.getNumber());
        }
    }

    /** Defers an OPEN claim until a date after the sheet's today. Refuses (409) a claim that is not
     *  OPEN, a date not after the sheet's today, and a claim dated in a closed period. */
    @Transactional
    public Claim defer(String sheetId, String user, long id, LocalDate until) {
        Sheet sheet = sheets.lock(sheetId, user);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Claim claim = claims.findForUpdate(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        periods.requireOpenOn(sheetId, claim.getDueBy());
        if (claim.getStatus() != ClaimStatus.OPEN) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a " + claim.getStatus() + " claim cannot be deferred");
        }
        if (until == null || !until.isAfter(sheet.getToday())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a claim is deferred to a date after today");
        }
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        claim.setDeferredUntil(until, sheet.getToday());
        Claim saved = claims.saveAndFlush(claim);
        audit.recordChange(entry("CLAIM_DEFERRED", sheetId, user, person, saved) + numbered(saved)
                + " until=" + until);
        rollup.recordMoves(sheetId, user, before);
        return saved;
    }

    /** A steward re-dates an OPEN or PENDING claim. Its due-by stays as it was fixed and a figure bound
     *  by a statement stays bound; its period (by its due-by) and number stay as they are. Refuses
     *  (409) a user who is not a steward, a claim in any other status, a claim whose due-by is in a
     *  closed period, and a date after the person's retirement. */
    @Transactional
    public Claim redate(String sheetId, String user, long id, LocalDate date) {
        Sheet sheet = sheets.lock(sheetId, user);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Claim claim = claims.findForUpdate(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        if (!roles.isSteward(sheetId, user)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "only a steward can re-date a claim");
        }
        if (!claim.getStatus().isOpen()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a " + claim.getStatus() + " claim cannot be re-dated");
        }
        if (date == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a new date is required");
        }
        periods.requireOpenOn(sheetId, claim.getDueBy());
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        requireNotRetiredOn(person, date);
        LocalDate old = claim.getDate();
        // Its due-by stays as fixed, so its period (and any per-period number) stays too.
        claim.setDate(date);
        Claim saved = claims.saveAndFlush(claim);
        audit.recordChange(entry("CLAIM_REDATED", sheetId, user, person, saved) + numbered(saved)
                + " old=" + old + " new=" + date);
        rollup.recordMoves(sheetId, user, before);
        return saved;
    }

    /** A steward sets a DRAFT, OPEN or PENDING claim's due-by directly. It stays as set: a holiday
     *  added later does not move it; overdue, the late charge, grace and the claim's period follow it.
     *  Refuses (409) a user who is not a steward, a claim in any other status, no date, and an old or
     *  new due-by in a closed period. */
    @Transactional
    public Claim setDueBy(String sheetId, String user, long id, LocalDate dueBy) {
        sheets.lock(sheetId, user);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Claim claim = claims.findForUpdate(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        if (!roles.isSteward(sheetId, user)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "only a steward can set a claim's due-by");
        }
        if (claim.getStatus() != ClaimStatus.DRAFT && !claim.getStatus().isOpen()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a " + claim.getStatus() + " claim's due-by cannot be set");
        }
        if (dueBy == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a new due-by is required");
        }
        periods.requireOpenOn(sheetId, claim.getDueBy());
        periods.requireOpenOn(sheetId, dueBy);
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        LocalDate old = claim.getDueBy();
        claim.setDueBy(dueBy);
        claim.setDueBySet(true);
        Claim saved = claims.saveAndFlush(claim);
        audit.recordChange(entry("CLAIM_DUE_BY_SET", sheetId, user, person, saved) + numbered(saved)
                + " old=" + old + " new=" + dueBy);
        rollup.recordMoves(sheetId, user, before);
        return saved;
    }

    /** Holds an OPEN or PENDING claim, or releases a held one: while held and not bound by a
     *  statement it counts in no live total, as a held person's claims do. Refuses (409) a claim in
     *  any other status. */
    @Transactional
    public Claim toggleHold(String sheetId, String user, long id) {
        sheets.lock(sheetId, user);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Claim claim = claims.findForUpdate(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        if (!claim.getStatus().isOpen()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a " + claim.getStatus() + " claim cannot be held or released");
        }
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        claim.setHeld(!claim.isHeld());
        Claim saved = claims.saveAndFlush(claim);
        audit.recordChange(entry(saved.isHeld() ? "CLAIM_HELD" : "CLAIM_RELEASED", sheetId, user, person, saved)
                + numbered(saved));
        rollup.recordMoves(sheetId, user, before);
        return saved;
    }

    /** A steward assigns a REVIEW claim's review to a user (trimmed). Refuses (409) a blank user, a
     *  claim not in REVIEW and a user who is not a steward. */
    @Transactional
    public Claim assignReview(String sheetId, String user, long id, String assignee) {
        String to = assignee == null ? "" : assignee.strip();
        if (to.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a review is assigned to a user");
        }
        sheets.lock(sheetId, user);
        Claim claim = claims.findForUpdate(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        if (claim.getStatus() != ClaimStatus.REVIEW) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a " + claim.getStatus() + " claim's review cannot be assigned");
        }
        if (!roles.isSteward(sheetId, user)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "only a steward can assign a review");
        }
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        claim.setReviewAssignee(to);
        Claim saved = claims.saveAndFlush(claim);
        audit.recordChange(entry("REVIEW_ASSIGNED", sheetId, user, person, saved) + " user=" + to);
        return saved;
    }

    /** A steward waives an OPEN or PENDING claim's late charge: it bears none from then on, whatever
     *  its overdue state. Refuses (409) a user who is not a steward, a claim in any other status, and
     *  a claim already waived. */
    @Transactional
    public Claim waive(String sheetId, String user, long id) {
        sheets.lock(sheetId, user);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Claim claim = claims.findForUpdate(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        if (!roles.isSteward(sheetId, user)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "only a steward can waive a late charge");
        }
        if (!claim.getStatus().isOpen()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a " + claim.getStatus() + " claim's late charge cannot be waived");
        }
        if (claim.isWaived()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the claim's late charge is already waived");
        }
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        claim.setWaived(true);
        Claim saved = claims.saveAndFlush(claim);
        audit.recordChange(entry("CLAIM_WAIVED", sheetId, user, person, saved) + numbered(saved));
        rollup.recordMoves(sheetId, user, before);
        return saved;
    }

    /** Raises a claim's proofs count by one. Refuses (409) a SETTLED or VOID claim and a claim dated
     *  in a closed period. */
    @Transactional
    public Claim addProof(String sheetId, String user, long id, String kind) {
        String chosen = kind == null || kind.isBlank() ? null : kind.strip();
        if (chosen != null && !chosen.equals("receipt") && !chosen.equals("photo")) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a proof is a receipt or a photo");
        }
        sheets.lock(sheetId, user);
        Claim claim = claims.findForUpdate(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        if (claim.getStatus() == ClaimStatus.SETTLED || claim.getStatus() == ClaimStatus.VOID
                || claim.getStatus() == ClaimStatus.DELETED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a " + claim.getStatus() + " claim takes no proof");
        }
        periods.requireOpenOn(sheetId, claim.getDueBy());
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        claim.setProofs(claim.getProofs() + 1);
        if ("photo".equals(chosen)) {
            claim.setProofPhotos(claim.getProofPhotos() + 1);
        }
        Claim saved = claims.saveAndFlush(claim);
        audit.recordChange(entry("CLAIM_PROOF_ADDED", sheetId, user, person, saved) + numbered(saved)
                + " proofs=" + saved.getProofs() + (chosen != null ? " kind=" + chosen : ""));
        return saved;
    }

    /** Writes a reminder for an OPEN or PENDING claim, on the sheet's today; when its previous
     *  reminder was at least the sheet's escalate-after days before, and it was never escalated, it
     *  is escalated (ESCALATE after the REMIND line). Refuses (409) a claim in
     *  any other status and one already reminded on the sheet's today. */
    @Transactional
    public Claim remind(String sheetId, String user, long id) {
        Sheet sheet = sheets.lock(sheetId, user);
        Claim claim = claims.findForUpdate(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        if (!claim.getStatus().isOpen()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a " + claim.getStatus() + " claim cannot be reminded");
        }
        LocalDate today = sheet.getToday();
        if (today.equals(claim.getRemindedOn())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the claim was already reminded today");
        }
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        LocalDate previous = claim.getRemindedOn();
        Integer gap = sheet.getEscalateAfter();
        boolean escalate = gap != null && previous != null && !claim.isEscalated()
                && !previous.plusDays(gap).isAfter(today);
        claim.setRemindedOn(today);
        if (escalate) {
            claim.setEscalated(true);
        }
        Claim saved = claims.saveAndFlush(claim);
        audit.recordChange(entry("REMIND", sheetId, user, person, saved) + numbered(saved));
        if (escalate) {
            audit.recordChange(entry("ESCALATE", sheetId, user, person, saved) + numbered(saved));
        }
        return saved;
    }

    /** Adds a comment (trimmed) to a claim in any status, by the user on the sheet's today. Refuses
     *  (409) a blank comment. */
    @Transactional
    public Claim addComment(String sheetId, String user, long id, String text) {
        Sheet sheet = sheets.lock(sheetId, user);
        String comment = text == null ? "" : text.strip();
        if (comment.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a comment cannot be empty");
        }
        Claim claim = claims.findForUpdate(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        comments.save(new ClaimComment(sheetId, claim.getId(), user, sheet.getToday(), comment));
        audit.recordChange(entry("COMMENT_ADDED", sheetId, user, person, claim) + numbered(claim)
                + " text=" + comment);
        return claim;
    }

    /** Adds a line to a DRAFT claim, whose amount becomes the total of its lines. Refuses (409) a
     *  claim that is not a DRAFT, one in a closed period (by its due-by) and one another user's open
     *  editor holds locked. Adding a line counts as editing the claim. */
    @Transactional
    public Claim addLine(String sheetId, String user, long id, String label, int qty, BigDecimal unit) {
        sheets.lock(sheetId, user);
        String text = label == null ? "" : label.strip();
        if (text.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a line needs a label");
        }
        if (qty < 1) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a line's quantity must be at least 1");
        }
        if (unit == null || unit.signum() < 0 || unit.stripTrailingZeros().scale() > 2) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a line's unit amount must be at least 0.00 with at most two decimals");
        }
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Claim claim = claims.findForUpdate(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        if (claim.getStatus() != ClaimStatus.DRAFT) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a " + claim.getStatus() + " claim takes no line");
        }
        requireNotLockedByOther(claim, user);
        periods.requireOpenOn(sheetId, claim.getDueBy());
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        ClaimLine line = lines.saveAndFlush(new ClaimLine(sheetId, claim.getId(), text, qty, unit.setScale(2)));
        claim.setAmount(linesTotal(lines.findBySheetIdAndClaimIdOrderByIdAsc(sheetId, claim.getId())));
        // Four eyes: the last editor may not settle or approve it.
        claim.setEditedBy(user);
        Claim saved = claims.saveAndFlush(claim);
        audit.recordChange(entry("CLAIM_LINE_ADDED", sheetId, user, person, saved)
                + " label=" + line.getLabel() + " qty=" + line.getQty() + " unit=" + line.getUnit().setScale(2).toPlainString());
        rollup.recordMoves(sheetId, user, before);
        return saved;
    }

    /** The total of a claim's lines: their quantities times unit amounts, added up. */
    private static BigDecimal linesTotal(List<ClaimLine> claimLines) {
        BigDecimal total = BigDecimal.ZERO.setScale(2);
        for (ClaimLine l : claimLines) {
            total = total.add(l.amount());
        }
        return total;
    }

    /** Each claim's lines as the screen shows them, oldest first, by claim id. */
    @Transactional
    public java.util.Map<Long, List<String>> lineTexts(String sheetId) {
        java.util.Map<Long, List<String>> out = new java.util.HashMap<>();
        for (ClaimLine l : lines.findBySheetIdOrderByIdAsc(sheetId)) {
            out.computeIfAbsent(l.getClaimId(), k -> new java.util.ArrayList<>()).add(l.line());
        }
        return out;
    }

    /** A claim's lines as the screen shows them, oldest first. */
    @Transactional
    public List<String> lineTexts(String sheetId, long claimId) {
        return lines.findBySheetIdAndClaimIdOrderByIdAsc(sheetId, claimId).stream().map(ClaimLine::line).toList();
    }

    /** Each claim's comment lines, oldest first, by claim id. */
    @Transactional
    public java.util.Map<Long, List<String>> commentLines(String sheetId) {
        java.util.Map<Long, List<String>> lines = new java.util.HashMap<>();
        for (ClaimComment c : comments.findBySheetIdOrderByIdAsc(sheetId)) {
            lines.computeIfAbsent(c.getClaimId(), k -> new java.util.ArrayList<>()).add(c.line());
        }
        return lines;
    }

    /** A claim's comment lines, oldest first. */
    @Transactional
    public List<String> commentLines(String sheetId, long claimId) {
        return comments.findBySheetIdAndClaimIdOrderByIdAsc(sheetId, claimId).stream().map(ClaimComment::line).toList();
    }

    /** Refuses (409) settling or approving a claim with no proofs whose due is above the proof
     *  threshold in force on the claim's date: its person's grade's (grade on the claim's date) when
     *  one is set, else the sheet's (a due of n/a, or no threshold, needs none). */
    private static void requireProof(Sheet sheet, Person person, Claim claim, BigDecimal due) {
        BigDecimal threshold = sheet.proofThresholdFor(person.gradeOn(claim.getDate()), claim.getDate());
        if (threshold == null || due == null || due.compareTo(threshold) <= 0) {
            return;
        }
        if (claim.getProofs() == 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a claim whose due is above the proof threshold needs a proof first");
        }
        for (String kind : sheet.getProofKinds()) {
            if (claim.proofsOfKind(kind) == 0) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "a claim whose due is above the proof threshold needs a " + kind + " proof first");
            }
        }
    }

    /** Refuses (409) opening a claim with an empty note whose due as an open claim is above the
     *  sheet's note threshold in force on the claim's date (a due of n/a, or no threshold, needs none). */
    private void requireNote(Sheet sheet, Claim claim) {
        BigDecimal threshold = sheet.noteThresholdOn(claim.getDate());
        if (threshold == null || (claim.getNote() != null && !claim.getNote().isBlank())) {
            return;
        }
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheet.getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        BigDecimal due = dueNow(sheet, person, claim, true, true);
        if (due != null && due.compareTo(threshold) > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a claim whose due is above the note threshold needs a note before it is opened");
        }
    }

    /** The sheet's today. */
    @Transactional
    public LocalDate today(String sheetId, String user) {
        return sheets.today(sheetId, user);
    }

    /** A steward approves a PENDING claim: it becomes SETTLED, its due frozen at its figure (bound
     *  when a statement binds it) with the late charge it has now. Refuses (409) a
     *  claim not PENDING, a user who is not a steward, and the user who opened or last edited the claim. */
    @Transactional
    public Claim approve(String sheetId, String user, long id) {
        Sheet sheet = sheets.lock(sheetId, user);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Claim claim = pendingForSteward(sheetId, user, id, "approve");
        if (user.equals(claim.getOpenedBy())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the user who opened a claim cannot approve it");
        }
        if (user.equals(claim.getEditedBy())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the user who last edited a claim cannot approve it");
        }
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        BigDecimal settledDue = dueNow(sheet, person, claim, true);
        requireProof(sheet, person, claim, settledDue);
        claim.setStatus(ClaimStatus.SETTLED);
        claim.setSettledDue(settledDue);
        // Approval settles it: it takes the next number in its sequence unless it has one already.
        if (claim.getNumber() == null) {
            claim.setNumber(nextNumber(sheet, user, claim.getDueBy()));
        }
        Claim saved = claims.saveAndFlush(claim);
        log(sheet, user, saved);
        audit.recordChange(entry("CLAIM_APPROVED", sheetId, user, person, saved) + numbered(saved)
                + " due=" + showDue(saved.getSettledDue()));
        notifyWatchers(sheetId, user, person, saved);
        rollup.recordMoves(sheetId, user, before);
        return saved;
    }

    /** A steward re-settles a SETTLED claim: its due is frozen again at the figure it would have
     *  today as an OPEN claim bound by no statement (the rates, grades, floor and late charge in force
     *  now). Refuses (409) a claim not SETTLED, a user who is not a steward, and a claim dated in a
     *  closed period. */
    @Transactional
    public Claim resettle(String sheetId, String user, long id) {
        Sheet sheet = sheets.lock(sheetId, user);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Claim claim = claims.findForUpdate(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        periods.requireOpenOn(sheetId, claim.getDueBy());
        if (claim.getStatus() != ClaimStatus.SETTLED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a " + claim.getStatus() + " claim cannot be re-settled");
        }
        if (!roles.isSteward(sheetId, user)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "only a steward can re-settle a claim");
        }
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        BigDecimal old = claim.getSettledDue();
        BigDecimal settledDue = dueNow(sheet, person, claim, false, true);
        claim.setSettledDue(settledDue);
        Claim saved = claims.saveAndFlush(claim);
        log(sheet, user, saved);
        audit.recordChange(entry("CLAIM_RESETTLED", sheetId, user, person, saved) + numbered(saved)
                + " old=" + showDue(old) + " new=" + showDue(saved.getSettledDue()));
        notifyWatchers(sheetId, user, person, saved);
        rollup.recordMoves(sheetId, user, before);
        return saved;
    }

    /** A steward rejects a PENDING claim with a reason: it goes back to OPEN, bound again by its
     *  person's last statement if that statement included it. Refuses (409) a claim not PENDING, a
     *  user who is not a steward, and a blank reason. */
    @Transactional
    public Claim reject(String sheetId, String user, long id, String reason) {
        Sheet sheet = sheets.lock(sheetId, user);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        String why = reason == null ? "" : reason.strip();
        if (why.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a rejection needs a reason");
        }
        Claim claim = pendingForSteward(sheetId, user, id, "reject");
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        claim.setStatus(ClaimStatus.OPEN);
        Claim saved = claims.saveAndFlush(claim);
        log(sheet, user, saved);
        audit.recordChange(entry("CLAIM_REJECTED", sheetId, user, person, saved) + numbered(saved)
                + " reason=" + why);
        rollup.recordMoves(sheetId, user, before);
        return saved;
    }

    /** A user whose role may reassign (by the permission matrix; by default a steward) moves a
     *  DRAFT, OPEN or PENDING claim to another person on the sheet. It keeps its
     *  date but takes the next number in its sequence (its old one is never used again; a draft has
     *  none and gets none), loses any figure a statement bound it to (it is live again until its new
     *  person's next statement), and is listed as its new person's newest claim. Refuses (409) a
     *  user whose role may not reassign, a claim in any other status, a correction (it corrects a claim of
     *  its own person), a claim dated in a closed period, a move to the person it is already with,
     *  and a new person retired before the claim's date. */
    @Transactional
    public Claim reassign(String sheetId, String user, long id, long toPersonId) {
        return reassign(sheetId, user, id, toPersonId, false);
    }

    /** As {@link #reassign(String, String, long, long)}; a bulk move ({@code bulk}) takes a claim
     *  already with the new person as moved (renumbered, re-listed and recorded) instead of refusing it. */
    @Transactional
    public Claim reassign(String sheetId, String user, long id, long toPersonId, boolean bulk) {
        Sheet sheet = sheets.lock(sheetId, user);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Claim claim = claims.findForUpdate(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        roles.requireAllowed(sheet, user, "reassign");
        ClaimStatus status = claim.getStatus();
        if (status != ClaimStatus.DRAFT && !status.isOpen()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a " + status + " claim cannot be reassigned");
        }
        if (claim.getCorrects() != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a correction cannot be reassigned");
        }
        periods.requireOpenOn(sheetId, claim.getDueBy());
        Person from = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        Person to = people.findByIdAndSheetId(toPersonId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "no such person on the sheet"));
        if (!bulk && from.getId().equals(to.getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the claim is already this person's");
        }
        requireNotRetiredOn(to, claim.getDate());
        claim.setPersonId(to.getId());
        if (claim.getNumber() != null) {
            // It takes the next number in its sequence; the old one is retired, never used again.
            String fresh = nextNumber(sheet, user, claim.getDueBy());
            claim.retireNumber(claim.getNumber());
            claim.setNumber(fresh);
        }
        claim.setStated(false);
        claim.setStatedDue(null);
        claim.setListOrder(claims.maxListOrder(sheetId) + 1);
        Claim saved = claims.saveAndFlush(claim);
        audit.recordChange(entry("CLAIM_REASSIGNED", sheetId, user, to, saved) + numbered(saved)
                + " from=" + from.getName() + " to=" + to.getName());
        rollup.recordMoves(sheetId, user, before);
        return saved;
    }

    /** Splits an amount off an OPEN claim: the claim keeps the rest of its amount and loses any
     *  figure a statement bound it to; a new OPEN claim with the split-off amount, the same date and
     *  note, no number (it takes one when settled), opened by the user and with a due-by fixed now from the terms in force
     *  on the sheet's today (the day it is created), is listed as its person's newest claim, naming the original as split-from.
     *  Refuses (409) an amount not above 0.00 and below the claim's amount, a claim not OPEN or
     *  deferred, a claim dated in a closed period, and a user whose role may not open a claim. */
    @Transactional
    public Claim split(String sheetId, String user, long id, BigDecimal amount) {
        Sheet sheet = sheets.lock(sheetId, user);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Claim claim = claims.findForUpdate(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        periods.requireOpenOn(sheetId, claim.getDueBy());
        if (claim.getStatus() != ClaimStatus.OPEN) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a " + claim.getStatus() + " claim cannot be split");
        }
        if (claim.isDeferredOn(sheet.getToday())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a deferred claim cannot be split");
        }
        roles.requireAllowed(sheet, user, "open");
        BigDecimal part = scaled(amount);
        if (part.signum() <= 0 || part.compareTo(claim.getAmount()) >= 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "the amount split off is more than 0.00 and less than the claim's amount");
        }
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        claim.setAmount(claim.getAmount().subtract(part));
        claim.setStated(false);
        claim.setStatedDue(null);
        Claim original = claims.saveAndFlush(claim);
        Claim split = new Claim(sheetId, claim.getPersonId(), part, claim.getDate(), claim.getNote());
        split.setTerms(termsFor(sheet, person, sheet.getToday()));
        split.setDueBy(holidays.businessDayAfter(sheetId, split.getDate(), split.getTerms()));
        split.setStatus(ClaimStatus.OPEN);
        // A split is OPEN: it takes its number only when settled.
        split.setOpenedBy(user);
        split.setSplitFrom(original.getNumber());
        // A split carries the original's tags.
        split.setTags(original.getTags());
        // A split is judged by the original alone: it is a late entry when the original is.
        split.setLateEntry(original.isLateEntry());
        // A split was already on the sheet: it keeps the rates that applied to its original.
        split.setAddedSeq(original.getAddedSeq());
        // The caller holds the sheet row locked, so list orders do not clash.
        split.setListOrder(claims.maxListOrder(sheetId) + 1);
        Claim saved = claims.saveAndFlush(split);
        log(sheet, user, saved);
        audit.recordChange(entry("CLAIM_SPLIT", sheetId, user, person, original) + numbered(original)
                + " into=" + (saved.getNumber() == null ? "" : saved.getNumber()));
        audit.recordChange(entry("CLAIM_OPENED", sheetId, user, person, saved) + numbered(saved));
        rollup.recordMoves(sheetId, user, before);
        return saved;
    }

    /** Part-settles an OPEN claim: splits {@code amount} off it exactly as {@link #split} does, then
     *  settles the new claim as the user exactly as {@link #changeStatus} does (PENDING when the clerk
     *  limit says so). The four-eyes rules and the proof rule are judged on the original claim (the
     *  new claim is opened by the user, who may still settle it here). Any refusal (409) refuses the
     *  whole action and changes nothing. Answers the new claim. */
    @Transactional
    public Claim partSettle(String sheetId, String user, long id, BigDecimal amount) {
        Sheet sheet = sheets.lock(sheetId, user);
        Claim claim = claims.findForUpdate(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        if (claim.getStatus() != ClaimStatus.OPEN) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a " + claim.getStatus() + " claim cannot be part-settled");
        }
        // Four eyes, judged on the original: neither its opener nor its last editor may settle part of it.
        if (user.equals(claim.getOpenedBy())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the user who opened a claim cannot settle it");
        }
        if (user.equals(claim.getEditedBy())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the user who last edited a claim cannot settle it");
        }
        // The proof rule, judged on the original at the due it has now.
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        requireProof(sheet, person, claim, dueNow(sheet, person, claim, true));
        Claim part = split(sheetId, user, id, amount);
        // A refusal here throws out of this transaction: the split is rolled back with it.
        return changeStatus(sheetId, user, part.getId(), ClaimStatus.SETTLED, null, true);
    }

    /** Appends the status the claim now has to its log: by the user, on the sheet's today, with its
     *  due as the screen shows it at this moment. */
    private void log(Sheet sheet, String user, Claim claim) {
        logs.save(new ClaimLog(sheet.getId(), claim.getId(), claim.getStatus(), user, sheet.getToday(),
                rollup.claimDue(sheet.getId(), claim)));
    }

    /** Each claim's status log lines, oldest first, by claim id. */
    @Transactional
    public java.util.Map<Long, List<String>> logLines(String sheetId) {
        java.util.Map<Long, List<String>> lines = new java.util.HashMap<>();
        for (ClaimLog l : logs.findBySheetIdOrderByIdAsc(sheetId)) {
            lines.computeIfAbsent(l.getClaimId(), k -> new java.util.ArrayList<>()).add(line(l));
        }
        return lines;
    }

    /** A claim's status log lines, oldest first. */
    @Transactional
    public List<String> logLines(String sheetId, long claimId) {
        return logs.findBySheetIdAndClaimIdOrderByIdAsc(sheetId, claimId).stream().map(ClaimService::line).toList();
    }

    private static String line(ClaimLog l) {
        return l.getStatus() + " by " + l.getChangedBy() + " on " + l.getChangedOn() + " due=" + showDue(l.getDue());
    }

    /** Whether the user is the approver named on the claim's person. */
    private boolean isApproverOf(String sheetId, String user, Claim claim) {
        return people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .map(Person::getApprover)
                .filter(user::equals)
                .isPresent();
    }

    /** The PENDING claim a steward approves or rejects, its date outside any closed period. */
    private Claim pendingForSteward(String sheetId, String user, long id, String verb) {
        Claim claim = claims.findForUpdate(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        periods.requireOpenOn(sheetId, claim.getDueBy());
        if (claim.getStatus() != ClaimStatus.PENDING) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a " + claim.getStatus() + " claim cannot be " + verb + "d");
        }
        if (!roles.isSteward(sheetId, user) && !isApproverOf(sheetId, user, claim)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "only a steward or the person's approver can " + verb + " a claim");
        }
        return claim;
    }

    /** The claim's due now, as settling would freeze it: the due its statement bound (late charge
     *  included) when bound and {@code bound}, else its figure live at the rate in force on its date for the grade in force then; null
     *  when n/a) with the late charge it has on the sheet's today, and at least the floor in force on its
     *  date (a correction: its figure alone). Rounded by the policy for the
     *  claim's rounding date (a correction: the date of the claim it corrects). */
    private BigDecimal dueNow(Sheet sheet, Person person, Claim claim, boolean bound) {
        return dueNow(sheet, person, claim, bound, claim.getStatus().isOpen());
    }

    /** As {@link #dueNow(Sheet, Person, Claim, boolean)}, the late charge applied when {@code open}. */
    private BigDecimal dueNow(Sheet sheet, Person person, Claim claim, boolean bound, boolean open) {
        // A claim bound by a statement has the due the statement bound, late charge and floor included.
        if (bound && claim.isStated()) {
            return claim.getStatedDue();
        }
        RoundingMode rounding = sheet.roundingFor(roundingDate(sheet.getId(), claim));
        BigDecimal figure = rateChain.inForce(sheet.getId(), person.gradeOn(claim.getDate()), claim.getDate(), claim.getAddedSeq())
                        .map(pct -> Sheet.rateFigure(claim.getAmount(), pct, rounding))
                        .orElse(null);
        return sheet.liveDue(figure, claim.getDate(),
                sheet.lateFrom(person.gradeOn(claim.getDate()), claim.getDate(), claim.getDueBy()),
                open && !claim.isWaived(), claim.isCorrection(), rounding);
    }

    /** How many OPEN and PENDING claims would show a different due if the grade's rate were
     *  {@code pct} on every date, and the sum of their differences (new due minus current due). */
    public record RatePreview(int count, BigDecimal diff) {}

    /** Previews a candidate rate for a grade: each OPEN or PENDING claim of a person on that grade
     *  (the grade in force on the claim's date) is due again at {@code pct}; a claim bound by a
     *  statement keeps its figure and a settled claim is not counted. Saves and audits nothing. */
    @Transactional
    public RatePreview previewRate(String sheetId, String user, String grade, BigDecimal pct) {
        Sheet sheet = sheets.load(sheetId, user);
        java.util.Map<Long, Person> byId = new java.util.HashMap<>();
        int count = 0;
        BigDecimal diff = BigDecimal.ZERO.setScale(2);
        for (Claim claim : claims.findBySheetIdOrderByListOrderDesc(sheetId)) {
            if (!claim.getStatus().isOpen() || claim.isStated()) {
                continue;
            }
            Person person = byId.computeIfAbsent(claim.getPersonId(), id -> people.findById(id).orElse(null));
            if (person == null || !grade.equals(person.gradeOn(claim.getDate()))) {
                continue;
            }
            BigDecimal current = dueNow(sheet, person, claim, true);
            RoundingMode rounding = sheet.roundingFor(roundingDate(sheetId, claim));
            BigDecimal candidate = sheet.liveDue(Sheet.rateFigure(claim.getAmount(), pct, rounding), claim.getDate(),
                    sheet.lateFrom(grade, claim.getDate(), claim.getDueBy()), !claim.isWaived(), claim.isCorrection(), rounding);
            if (current == null ? candidate == null : candidate != null && current.compareTo(candidate) == 0) {
                continue;
            }
            count++;
            diff = diff.add((candidate == null ? BigDecimal.ZERO : candidate)
                    .subtract(current == null ? BigDecimal.ZERO : current));
        }
        return new RatePreview(count, diff.setScale(2, RoundingMode.HALF_UP));
    }

    private static String numbered(Claim claim) {
        return claim.getNumber() != null ? " number=" + claim.getNumber() : "";
    }

    private static String showDue(BigDecimal due) {
        return due == null ? "n/a" : due.setScale(2).toPlainString();
    }

    /** The date that decides how the claim rounds: for a correction, the date of the claim it corrects. */
    @Transactional
    public LocalDate roundingDate(String sheetId, Claim claim) {
        return claim.getCorrects() == null ? claim.getDate()
                : Claim.roundingDate(claim, claims.findBySheetIdAndPersonIdOrderByIdDesc(sheetId, claim.getPersonId()));
    }

    /** The number a claim due by {@code date} takes on settlement. While the sheet's period numbering is
     *  on (a from-date on or before the sheet's today) it is numbered within its period,
     *  {@code <period>-<n>} from 1 in each period, or {@code X-<n>} when in no period; otherwise it
     *  takes the next number of its fiscal year (that of {@code date}), {@code <FY>-<n>} from 1 in each
     *  fiscal year, in the sequence shared by the sheets of its tree. The caller holds the sheet row locked, so numbers do not clash. */
    public String nextNumberOn(Sheet sheet, String user, LocalDate date) {
        return nextNumber(sheet, user, date);
    }

    /** Keeps each of the tags as used on the sheet (a claim brought in from another sheet). */
    public void recordTagsOn(String sheetId, String tags) {
        recordTagsUsed(sheetId, tags);
    }

    private String nextNumber(Sheet sheet, String user, LocalDate date) {
        LocalDate from = sheet.getPeriodNumberingFrom();
        if (from == null || sheet.getToday().isBefore(from)) {
            return sheets.takeFiscalClaimNumber(sheet.getId(), user, sheet.fiscalYearName(date));
        }
        String prefix = periods.periodOn(sheet.getId(), date).map(p -> p.getName()).orElse("X") + "-";
        long last = 0;
        for (Claim c : claims.findBySheetIdOrderByIdDesc(sheet.getId())) {
            java.util.List<String> taken = new java.util.ArrayList<>();
            taken.add(c.getNumber());
            if (!c.getFormerNumbers().isEmpty()) {
                taken.addAll(java.util.Arrays.asList(c.getFormerNumbers().split(" ")));
            }
            for (String n : taken) {
                if (n != null && n.startsWith(prefix) && n.length() > prefix.length()
                        && n.substring(prefix.length()).chars().allMatch(Character::isDigit)) {
                    last = Math.max(last, Long.parseLong(n.substring(prefix.length())));
                }
            }
        }
        return prefix + (last + 1);
    }

    /** Typed tags, comma separated: each trimmed and lower-cased, blanks and repeats dropped, sorted
     *  and joined with commas; '' when none. */
    public static String tagsKey(String tags) {
        if (tags == null) {
            return "";
        }
        return java.util.Arrays.stream(tags.split(","))
                .map(t -> t.strip().toLowerCase(java.util.Locale.ROOT))
                .filter(t -> !t.isEmpty())
                .distinct().sorted()
                .collect(java.util.stream.Collectors.joining(","));
    }

    /** Keeps each of the tags as used on the sheet. */
    private void recordTagsUsed(String sheetId, String tags) {
        if (tags == null || tags.isEmpty()) {
            return;
        }
        for (String tag : tags.split(",")) {
            if (!sheetTags.existsBySheetIdAndTag(sheetId, tag)) {
                sheetTags.save(new SheetTag(sheetId, tag));
            }
        }
    }

    /** Every tag ever used on the sheet, in tag order. */
    @Transactional
    public List<String> tagsUsed(String sheetId, String user) {
        sheets.load(sheetId, user);
        return sheetTags.findBySheetIdOrderByTagAsc(sheetId).stream().map(SheetTag::getTag).toList();
    }

    /** A typed external reference, trimmed; blank is none. */
    private static String refKey(String ref) {
        return ref == null || ref.isBlank() ? null : ref.strip();
    }

    private static ResponseStatusException refUsed(String ref) {
        return new ResponseStatusException(HttpStatus.CONFLICT, "the reference " + ref + " is already used on the sheet");
    }

    /** A typed claim number to correct, trimmed; blank is none. */
    private static String correctsKey(String corrects) {
        return corrects == null || corrects.isBlank() ? null : corrects.strip();
    }

    /** Refuses (409) a negative amount unless it names, by number, a SETTLED claim of the same person
     *  it corrects; and refuses a non-negative amount that names one (only a correction corrects).
     *  A correction may not exceed what remains of its target: the target's amount less the corrections
     *  already made against it (VOID and DELETED ones, and the claim being edited ({@code selfId}), left out). */
    private void requireCorrects(String sheetId, long personId, BigDecimal amount, String corrects, Long selfId) {
        if (amount.signum() >= 0) {
            if (corrects != null) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "only a negative amount corrects a claim");
            }
            return;
        }
        if (corrects == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a negative amount must name the claim it corrects");
        }
        List<Claim> personClaims = claims.findBySheetIdAndPersonIdOrderByIdDesc(sheetId, personId);
        Claim target = personClaims.stream()
                .filter(c -> corrects.equals(c.getNumber()) && c.getStatus() == ClaimStatus.SETTLED)
                .findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT,
                        "claim " + corrects + " is not a SETTLED claim of this person"));
        BigDecimal remaining = target.getAmount();
        for (Claim c : personClaims) {
            if (corrects.equals(c.getCorrects()) && !c.getId().equals(selfId)
                    && c.getStatus() != ClaimStatus.VOID && c.getStatus() != ClaimStatus.DELETED) {
                remaining = remaining.add(c.getAmount());
            }
        }
        if (amount.negate().compareTo(remaining) > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "the correction exceeds the " + remaining.setScale(2, java.math.RoundingMode.HALF_UP)
                            + " that remains of claim " + corrects);
        }
    }

    /** Refuses (409) a claim dated after the person's retirement date, or within a past retirement
     *  (after its from and before its to). */
    private static void requireNotRetiredOn(Person person, LocalDate date) {
        if (person.isRetiredOn(date)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, person.getRetiredFrom() != null && date.isAfter(person.getRetiredFrom())
                    ? "the person is retired from " + person.getRetiredFrom()
                    : "the person was retired on " + date);
        }
    }

    /** An audit record for a claim: the amount as the screen shows it, the date as yyyy-mm-dd. */
    private static String entry(String event, String sheetId, String user, Person person, Claim claim) {
        return event + " sheet=" + sheetId + " by=" + user + " person=" + person.getName()
                + " amount=" + claim.getAmount().setScale(2).toPlainString() + " date=" + claim.getDate();
    }

    private static BigDecimal scaled(BigDecimal amount) {
        return amount.setScale(2, RoundingMode.UNNECESSARY);
    }

    /** The terms a new claim's due-by is fixed with (its due-by being the terms-th business day after
     *  its date, skipping Saturdays, Sundays and the sheet's holidays now): the first of the person's
     *  own terms, the terms of the grade they have on the day and the sheet's terms, each as in force
     *  on that day: the day the claim is created (the sheet's today then). */
    private static int termsFor(Sheet sheet, Person person, LocalDate date) {
        Integer own = person.termsOn(date);
        return own != null ? own : sheet.termsFor(person.gradeOn(date), date);
    }

    private static String note(String note) {
        return note == null ? "" : note.strip();
    }
}
