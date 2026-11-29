package net.officefloor.hq.app.claims;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import net.officefloor.hq.app.holidays.HolidayService;
import net.officefloor.hq.app.people.Person;
import net.officefloor.hq.app.people.PersonRepository;
import net.officefloor.hq.app.people.WatchNotices;
import net.officefloor.hq.app.periods.Period;
import net.officefloor.hq.app.periods.PeriodService;
import net.officefloor.hq.app.rollup.Rollup;
import net.officefloor.hq.app.settings.Role;
import net.officefloor.hq.app.settings.SettingService;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class ClaimService {

    private final ClaimRepository claims;
    private final PersonRepository people;
    private final SheetService sheets;
    private final ClaimFigures figures;
    private final Rollup rollup;
    private final PeriodService periods;
    private final SettingService settings;
    private final ApplicationEventPublisher events;
    private final ClaimLogRepository log;
    private final WatchNotices notices;
    private final RetiredNumberRepository retired;
    private final HolidayService holidays;
    private final SheetTagRepository sheetTags;
    private final VoidReasonService voidReasons;
    private final ClaimCommentRepository comments;
    private final ClaimLineRepository lines;
    private final jakarta.persistence.EntityManager entities;

    public ClaimService(ClaimRepository claims, PersonRepository people, SheetService sheets,
                        ClaimFigures figures, Rollup rollup, PeriodService periods, SettingService settings,
                        ApplicationEventPublisher events, ClaimLogRepository log, WatchNotices notices,
                        RetiredNumberRepository retired, HolidayService holidays, SheetTagRepository sheetTags,
                        VoidReasonService voidReasons, ClaimCommentRepository comments,
                        ClaimLineRepository lines, jakarta.persistence.EntityManager entities) {
        this.entities = entities;
        this.lines = lines;
        this.comments = comments;
        this.voidReasons = voidReasons;
        this.sheetTags = sheetTags;
        this.holidays = holidays;
        this.retired = retired;
        this.notices = notices;
        this.log = log;
        this.settings = settings;
        this.periods = periods;
        this.claims = claims;
        this.people = people;
        this.sheets = sheets;
        this.figures = figures;
        this.rollup = rollup;
        this.events = events;
    }

    /** The due-by a claim of the person dated {@code on} is fixed with when it is created: the terms-th business day
     *  after its date, skipping Saturdays, Sundays and the sheet's holidays as they are now. */
    private LocalDate dueByOf(String sheetId, Person person, LocalDate on) {
        return holidays.businessDaysAfter(sheetId, on, termsOf(sheetId, person));
    }

    /** The terms a claim of the person is fixed with when it is created: those in force on the day it is created (the
     *  sheet's today) — the person's own terms then, else the terms then of the grade they have then, else the sheet's
     *  terms then — whatever the claim's date. */
    private int termsOf(String sheetId, Person person) {
        return figures.terms(sheetId, person, sheets.today(sheetId));
    }

    /** Every claim on the sheet, newest first. */
    @Transactional(readOnly = true)
    public List<Claim> list(String sheetId) {
        return claims.findBySheetIdOrderByListedDesc(sheetId);
    }

    /** Add a claim to a person on the sheet; a blank date takes the sheet's entry date while it is set, otherwise the
     *  sheet's today. Refused (409, nothing written) when
     *  its due-by (the terms it gets, counted in business days after its date) falls inside a closed period, or after the person's retirement date,
     *  or its external reference (trimmed; blank: none) is already used on the sheet, ignoring case. */
    @Transactional
    public Claim add(String sheetId, String user, long personId, BigDecimal amount, String date, String note,
                     String corrects, String ref) {
        return add(sheetId, user, personId, amount, date, note, corrects, ref, null);
    }

    /** {@link #add}, with the claim's tags: a comma separated text, each tag trimmed and lower-cased, repeats
     *  dropped (null or blank: none). */
    @Transactional
    public Claim add(String sheetId, String user, long personId, BigDecimal amount, String date, String note,
                     String corrects, String ref, String tags) {
        sheets.load(sheetId, user);
        LocalDate on = date == null || date.isBlank()
                ? settings.entryDate(sheetId).orElseGet(() -> sheets.today(sheetId))
                : dateOr(sheetId, date);
        Person person = personOf(sheetId, personId);
        // the claim belongs to the period of the due-by it is fixed with
        LocalDate dueBy = dueByOf(sheetId, person, on);
        periods.requireOpen(sheetId, dueBy);
        Rollup.Snapshot before = rollup.snapshot(sheetId);
        requireNotRetired(person, on);
        String correctsNumber = correctsOf(sheetId, personId, amount, corrects, null);
        String reference = refOf(ref);
        requireRefFree(sheetId, reference, null);
        Claim claim = new Claim(sheetId, personId, amount, on, noteOf(note), dueBy);
        claim.setAddedSeq(claims.nextAddedSeq());
        claim.fixDueBy(dueBy, termsOf(sheetId, person));
        claim.setCorrects(correctsNumber);
        claim.setRef(reference);
        claim.setTags(tagsOf(tags));
        // added while its period is soft-closed: a late entry
        claim.setLateEntry(periods.softClosedOn(sheetId, dueBy));
        Claim saved = claims.saveAndFlush(claim);
        remember(sheetId, saved.getTags());
        logStatus(sheetId, user, person, saved);
        events.publishEvent(ClaimChanged.added(user, person.getName(), saved));
        if (saved.isLateEntry()) events.publishEvent(ClaimChanged.lateEntry(user, person.getName(), saved));
        rollup.audit(sheetId, user, before);
        return saved;
    }

    /** Change a DRAFT claim's amount, date and note; a blank date takes the sheet's today. Refused (409, nothing
     *  written) when the claim is not a DRAFT — an open claim is changed by voiding it and adding a new one — or is
     *  dated, or would be moved, inside a closed period, or would take an external reference another claim on the sheet
     *  uses (ignoring case). A null {@code ref} keeps the claim's reference; a blank one removes it. */
    @Transactional
    public Claim update(String sheetId, String user, long id, BigDecimal amount, String date, String note,
                        String corrects, String ref) {
        return update(sheetId, user, id, amount, date, note, corrects, ref, null);
    }

    /** {@link #update}, with the claim's tags: a null {@code tags} keeps them; otherwise as on {@link #add}. */
    @Transactional
    public Claim update(String sheetId, String user, long id, BigDecimal amount, String date, String note,
                        String corrects, String ref, String tags) {
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        if (claim.getStatus() != ClaimStatus.DRAFT) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a " + claim.getStatus() + " claim cannot be edited");
        }
        requireNotLockedByOther(sheetId, user, claim);
        // a claim with lines has their total as its amount: an edit typing another amount is refused
        List<ClaimLine> itsLines = lines.findBySheetIdAndClaimIdOrderByIdAsc(sheetId, claim.getId());
        if (!itsLines.isEmpty() && amount.compareTo(totalOf(itsLines)) != 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a claim with lines has their total as its amount");
        }
        LocalDate on = dateOr(sheetId, date);
        // an edit leaves the due-by, and so the claim's period, as it is
        periods.requireOpen(sheetId, claim.getDueBy());
        requireNotRetired(personOf(sheetId, claim.getPersonId()), on);
        String correctsNumber = correctsOf(sheetId, claim.getPersonId(), amount, corrects, claim.getId());
        String reference = ref == null ? claim.getRef() : refOf(ref);
        requireRefFree(sheetId, reference, claim.getId());
        Rollup.Snapshot before = rollup.snapshot(sheetId);
        claim.setRef(reference);
        if (tags != null) claim.setTags(tagsOf(tags));
        claim.setAmount(amount);
        claim.setDate(on);
        claim.setNote(noteOf(note));
        claim.setCorrects(correctsNumber);
        // four eyes: whoever last edited a claim cannot also settle or approve it
        claim.setEditedBy(user);
        // saving the editor releases its lock
        claim.unlock();
        Claim saved = claims.saveAndFlush(claim);
        remember(sheetId, saved.getTags());
        events.publishEvent(ClaimChanged.edited(user, personOf(sheetId, saved.getPersonId()).getName(), saved));
        rollup.audit(sheetId, user, before);
        return saved;
    }

    /** Move a claim to {@code next}; refused (409, nothing written) when its status does not allow it, and
     *  (403, nothing written) when the user settling it is the one who opened it or last edited it, and (409) when it is dated inside a
     *  closed period. A clerk settling a claim whose due is above the sheet's clerk limit puts it PENDING instead, for a
     *  steward to approve or reject (a due of n/a is within any limit; a steward settles anything). */
    @Transactional
    public Claim changeStatus(String sheetId, String user, long id, ClaimStatus next) {
        return changeStatus(sheetId, user, id, next, null);
    }

    /** Settle a claim as one of a bulk settle (as {@link #changeStatus}): when it goes through, the claim is marked with
     *  the bulk settle's batch number, taken from {@code batch} (which gives out the sheet's next number the first time
     *  it is asked) in the same transaction — a refusal writes nothing, a batch number included. */
    @Transactional
    public Claim settleInBatch(String sheetId, String user, long id, java.util.function.IntSupplier batch) {
        Claim saved = changeStatus(sheetId, user, id, ClaimStatus.SETTLED, null);
        saved.setSettleBatch(batch.getAsInt());
        return claims.saveAndFlush(saved);
    }

    /** Void a claim (as {@link #changeStatus}); while the sheet has void reasons, {@code reason} must be one of them
     *  (refused, 400, nothing written, otherwise): the claim keeps it and CLAIM_VOIDED ends with reason=it. */
    @Transactional
    public Claim voidClaim(String sheetId, String user, long id, String reason) {
        return changeStatus(sheetId, user, id, ClaimStatus.VOID, reason);
    }

    private Claim changeStatus(String sheetId, String user, long id, ClaimStatus next, String voidReason) {
        return changeStatus(sheetId, user, id, next, voidReason, false);
    }

    /** As {@link #changeStatus}; {@code judgedElsewhere}: the four-eyes and proof rules were judged on another claim
     *  (the original of a part-settle), so they are not judged again on this one. */
    /** Settle a claim (as {@link #changeStatus}) as of a past day: it is frozen at {@code due}, its figure as it stood
     *  at the end of {@code on} (worked out by {@link SettleAsOf}), and CLAIM_SETTLED ends with on=<that date>. */
    @Transactional
    public Claim settleAsOf(String sheetId, String user, long id, LocalDate on, BigDecimal due) {
        return changeStatus(sheetId, user, id, ClaimStatus.SETTLED, null, false, on, due);
    }

    private Claim changeStatus(String sheetId, String user, long id, ClaimStatus next, String voidReason,
                               boolean judgedElsewhere) {
        return changeStatus(sheetId, user, id, next, voidReason, judgedElsewhere, null, null);
    }

    private Claim changeStatus(String sheetId, String user, long id, ClaimStatus next, String voidReason,
                               boolean judgedElsewhere, LocalDate asOf, BigDecimal asOfDue) {
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        String reason = next == ClaimStatus.VOID ? voidReasons.required(sheetId, voidReason) : null;
        if (next == ClaimStatus.VOID && claim.getStatus() == ClaimStatus.SETTLED) return voidSettled(sheetId, user, claim, reason);
        // the permission matrix: which roles may open, settle or void a claim
        if (next == ClaimStatus.OPEN) settings.requireMay(sheetId, user, "open");
        // while the person's flag is in force only a steward opens their claims
        if (next == ClaimStatus.OPEN && personOf(sheetId, claim.getPersonId()).flaggedOn(sheets.today(sheetId))
                && settings.roleOf(sheetId, user) != net.officefloor.hq.app.settings.Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "only a steward opens a flagged person's claim");
        }
        else if (next == ClaimStatus.SETTLED) settings.requireMay(sheetId, user, "settle");
        else if (next == ClaimStatus.VOID) settings.requireMay(sheetId, user, "void");
        periods.requireOpen(sheetId, claim.getDueBy());
        if (next == ClaimStatus.PENDING || !claim.getStatus().canBecome(next)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a " + claim.getStatus() + " claim cannot become " + next);
        }
        // a deferred claim cannot be settled until the sheet's today reaches its deferred-until date
        if (next == ClaimStatus.SETTLED && claim.deferredOn(sheets.today(sheetId))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a deferred claim cannot be settled yet");
        }
        // four eyes: whoever opened or last edited a claim cannot also settle it
        if (next == ClaimStatus.SETTLED && !judgedElsewhere && claim.openedOrEditedBy(user)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "the user who opened or last edited a claim cannot settle it");
        }
        // a claim above the proof threshold needs a proof before it is settled, whatever the clerk limit
        if (next == ClaimStatus.SETTLED && !judgedElsewhere) requireProof(sheetId, claim);
        // a claim above the note threshold needs a note before it is opened
        if (next == ClaimStatus.OPEN) requireNote(sheetId, claim);
        // a period's cap on the OPEN or PENDING claims each person may have in it
        if (next == ClaimStatus.OPEN) periods.requireUnderCap(sheetId, claim.getPersonId(), claim.getDueBy());
        // the sheet's maximum of OPEN or PENDING claims per person
        if (next == ClaimStatus.OPEN) requireUnderMaxOpen(sheetId, claim);
        if (next == ClaimStatus.SETTLED && aboveLimit(sheetId, user, claim)) next = ClaimStatus.PENDING;
        // the pending day is the sheet's today each time the claim goes to PENDING (the latest time counts)
        if (next == ClaimStatus.PENDING) claim.setPendingOn(sheets.today(sheetId));
        // a claim above the review threshold in force on its date goes to REVIEW, unnumbered, until a steward reviews it
        if (next == ClaimStatus.OPEN && aboveReview(sheetId, claim)) {
            claim.setOpenedBy(user);
            claim.setReviewOn(sheets.today(sheetId));
            next = ClaimStatus.REVIEW;
        }
        Rollup.Snapshot before = rollup.snapshot(sheetId);
        if (next == ClaimStatus.OPEN) claim.setOpenedBy(user);
        // a claim takes its number when it is settled (not when it goes PENDING) and keeps it, voided too; a number
        // is never given out again, and a claim numbered before keeps the number it has
        if (next == ClaimStatus.SETTLED && claim.getNumber() == null) number(sheetId, claim);
        Person person = personOf(sheetId, claim.getPersonId());
        // settling fixes the due at its figure now, its late charge frozen in (worked out while still OPEN); later
        // rate, grade, late percent or today changes do not alter it
        BigDecimal settledDue = next != ClaimStatus.SETTLED ? null
                : asOf != null ? asOfDue : figureOf(sheetId, person, claim);
        claim.setStatus(next);
        if (next == ClaimStatus.SETTLED) claim.setSettledDue(settledDue);
        if (next == ClaimStatus.VOID) claim.setVoidReason(reason);
        Claim saved = claims.saveAndFlush(claim);
        logStatus(sheetId, user, person, saved);
        ClaimChanged change = ClaimChanged.statusChanged(user, person.getName(), saved);
        if (asOf != null && saved.getStatus() == ClaimStatus.SETTLED) change = change.withOn(asOf);
        events.publishEvent(change);
        if (saved.getStatus() == ClaimStatus.SETTLED) notices.notifyWatchers(sheetId, user, person, saved.getNumber());
        rollup.audit(sheetId, user, before);
        return saved;
    }

    /** Delete a DRAFT claim: it is DELETED, counts nowhere and cannot be edited, opened or voided; its log gains a
     *  DELETED line and CLAIM_DELETED is written. Refused (409, nothing written) when the claim is not a DRAFT or is
     *  dated inside a closed period, and (423) while another user has its editor open. */
    @Transactional
    public Claim delete(String sheetId, String user, long id) {
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        if (!claim.getStatus().canBecome(ClaimStatus.DELETED)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a " + claim.getStatus() + " claim cannot be deleted");
        }
        periods.requireOpen(sheetId, claim.getDueBy());
        requireNotLockedByOther(sheetId, user, claim);
        return moveDeleted(sheetId, user, claim, ClaimStatus.DELETED);
    }

    /** Restore a DELETED claim on the sheet-today it was deleted (its log's latest DELETED date): it is a DRAFT again,
     *  its log gains a DRAFT line and CLAIM_RESTORED is written. Refused (409, nothing written) when the claim is not
     *  DELETED, the sheet's today is another day, or it is dated inside a closed period. */
    @Transactional
    public Claim restore(String sheetId, String user, long id) {
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        if (!claim.getStatus().canBecome(ClaimStatus.DRAFT)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a " + claim.getStatus() + " claim cannot be restored");
        }
        LocalDate deletedOn = null;
        for (ClaimLogEntry e : log.findBySheetIdAndClaimIdOrderByIdAsc(sheetId, claim.getId())) {
            if (e.getStatus() == ClaimStatus.DELETED) deletedOn = e.getOnDate();
        }
        if (deletedOn == null || !deletedOn.equals(sheets.today(sheetId))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a claim is restored only on the day it was deleted");
        }
        periods.requireOpen(sheetId, claim.getDueBy());
        // a restored correction counts against its target again
        if (claim.getCorrects() != null && claim.isCorrection()) {
            requireWithinRemains(claims.findBySheetIdAndPersonIdOrderByIdAsc(sheetId, claim.getPersonId()),
                    claim.getAmount(), claim.getCorrects(), claim.getId());
        }
        return moveDeleted(sheetId, user, claim, ClaimStatus.DRAFT);
    }

    private Claim moveDeleted(String sheetId, String user, Claim claim, ClaimStatus next) {
        Rollup.Snapshot before = rollup.snapshot(sheetId);
        Person person = personOf(sheetId, claim.getPersonId());
        claim.setStatus(next);
        claim.unlock();
        Claim saved = claims.saveAndFlush(claim);
        logStatus(sheetId, user, person, saved);
        events.publishEvent(ClaimChanged.statusChanged(user, person.getName(), saved));
        rollup.audit(sheetId, user, before);
        return saved;
    }

    /** How many days after its settlement (the status log's latest SETTLED date) a steward may still void a claim. */
    static final int VOID_SETTLED_DAYS = 7;

    /** A steward voids a SETTLED claim within {@link #VOID_SETTLED_DAYS} days of its settlement, by the sheet's today:
     *  its frozen figure leaves every total, it keeps its number, and CLAIM_VOIDED ends with reversed=the frozen figure.
     *  Refused (403, nothing written) when the user is not a steward; (409) when it is dated inside a closed period or
     *  the sheet's today is more than the window after its settlement. */
    private Claim voidSettled(String sheetId, String user, Claim claim, String reason) {
        if (settings.roleOf(sheetId, user) != Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "only a steward voids a settled claim");
        }
        periods.requireOpen(sheetId, claim.getDueBy());
        LocalDate settledOn = null;
        for (ClaimLogEntry e : log.findBySheetIdAndClaimIdOrderByIdAsc(sheetId, claim.getId())) {
            if (e.getStatus() == ClaimStatus.SETTLED) settledOn = e.getOnDate();
        }
        LocalDate today = sheets.today(sheetId);
        if (settledOn == null || today.isAfter(settledOn.plusDays(VOID_SETTLED_DAYS))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a settled claim may be voided only within " + VOID_SETTLED_DAYS + " days of its settlement");
        }
        Rollup.Snapshot before = rollup.snapshot(sheetId);
        Person person = personOf(sheetId, claim.getPersonId());
        claim.setStatus(ClaimStatus.VOID);
        claim.setVoidReason(reason);
        Claim saved = claims.saveAndFlush(claim);
        logStatus(sheetId, user, person, saved);
        events.publishEvent(ClaimChanged.voidedSettled(user, person.getName(), saved));
        rollup.audit(sheetId, user, before);
        return saved;
    }

    /** Defer an OPEN claim until {@code until}, a date after the sheet's today: until then it counts in no total, is
     *  not overdue, cannot be settled and is left unbound by a statement — but a claim a statement binds is deferred only once
     *  that binding ends. Refused (409, nothing written) when the claim
     *  is not OPEN, the date is not after today, or the claim is dated inside a closed period. */
    @Transactional
    public Claim defer(String sheetId, String user, long id, LocalDate until) {
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        if (claim.getStatus() != ClaimStatus.OPEN) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a " + claim.getStatus() + " claim cannot be deferred");
        }
        if (!until.isAfter(sheets.today(sheetId))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a claim is deferred to a date after today");
        }
        periods.requireOpen(sheetId, claim.getDueBy());
        Rollup.Snapshot before = rollup.snapshot(sheetId);
        Person person = personOf(sheetId, claim.getPersonId());
        claim.setDeferredUntil(until);
        // a claim a statement binds stays counted (and settleable) while bound: the deferral takes effect once the binding ends
        Claim saved = claims.saveAndFlush(claim);
        events.publishEvent(ClaimChanged.deferred(user, person.getName(), saved));
        rollup.audit(sheetId, user, before);
        return saved;
    }

    /** Hold an OPEN or PENDING claim, or release a held one (CLAIM_HELD / CLAIM_RELEASED): a held claim still counts
     *  in every total. Refused (409, nothing
     *  written) when the claim is in any other status. */
    @Transactional
    public Claim toggleHold(String sheetId, String user, long id) {
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        if (claim.getStatus() != ClaimStatus.OPEN && claim.getStatus() != ClaimStatus.PENDING) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a " + claim.getStatus() + " claim cannot be held or released");
        }
        Rollup.Snapshot before = rollup.snapshot(sheetId);
        Person person = personOf(sheetId, claim.getPersonId());
        claim.setHeld(!claim.isHeld());
        Claim saved = claims.saveAndFlush(claim);
        events.publishEvent(ClaimChanged.heldOrReleased(user, person.getName(), saved));
        rollup.audit(sheetId, user, before);
        return saved;
    }

    /** A steward waives an OPEN or PENDING claim's late charge: from then on it bears none, whatever its overdue state
     *  (CLAIM_WAIVED). Refused (403, nothing written) when the user is not a steward; (409) when the claim is in any
     *  other status or is already waived. */
    @Transactional
    public Claim waive(String sheetId, String user, long id) {
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        if (settings.roleOf(sheetId, user) != Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "only a steward waives a late charge");
        }
        if (claim.getStatus() != ClaimStatus.OPEN && claim.getStatus() != ClaimStatus.PENDING) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a " + claim.getStatus() + " claim cannot be waived");
        }
        if (claim.isWaived()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the claim's late charge is already waived");
        }
        Rollup.Snapshot before = rollup.snapshot(sheetId);
        Person person = personOf(sheetId, claim.getPersonId());
        claim.setWaived(true);
        Claim saved = claims.saveAndFlush(claim);
        events.publishEvent(ClaimChanged.waived(user, person.getName(), saved));
        rollup.audit(sheetId, user, before);
        return saved;
    }

    /** Share a claim with another person on the sheet at a percent of its due (two decimals, more than 0.00):
     *  CLAIM_SHARED is written, then the figures it moved. Refused (nothing written): 409 when the claim is SETTLED,
     *  VOID or DELETED, the person is the claim's own or already holds a share of it, or the shares would come to
     *  more than 100.00; 400 for a share of 0.00 or less. */
    @Transactional
    public Claim share(String sheetId, String user, long id, long withPersonId, BigDecimal share) {
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        if (claim.getStatus() == ClaimStatus.SETTLED || claim.getStatus() == ClaimStatus.VOID
                || claim.getStatus() == ClaimStatus.DELETED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a " + claim.getStatus() + " claim cannot be shared");
        }
        if (share.signum() <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a share is more than 0.00");
        }
        Person person = personOf(sheetId, claim.getPersonId());
        Person with = personOf(sheetId, withPersonId);
        if (with.getId().equals(person.getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a claim is not shared with its own person");
        }
        if (claim.getShares().stream().anyMatch(s -> s.getPersonId().equals(with.getId()))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the person already holds a share of the claim");
        }
        if (claim.sharedPct().add(share).compareTo(new BigDecimal("100.00")) > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the shares would come to more than 100.00");
        }
        Rollup.Snapshot before = rollup.snapshot(sheetId);
        claim.addShare(new ClaimShare(with.getId(), share.setScale(2)));
        Claim saved = claims.saveAndFlush(claim);
        events.publishEvent(ClaimChanged.shared(user, person.getName(), saved, with.getName(), share));
        rollup.audit(sheetId, user, before);
        return saved;
    }

    /** Remind an OPEN or PENDING claim: REMIND is written and the claim records the sheet's today as its reminded date.
     *  Refused (409, nothing written) when the claim is in any other status or was already reminded on the sheet's today. */
    @Transactional
    public Claim remind(String sheetId, String user, long id) {
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        if (claim.getStatus() != ClaimStatus.OPEN && claim.getStatus() != ClaimStatus.PENDING) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a " + claim.getStatus() + " claim cannot be reminded");
        }
        LocalDate today = sheets.today(sheetId);
        if (today.equals(claim.getRemindedOn())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a claim is reminded once per day");
        }
        Person person = personOf(sheetId, claim.getPersonId());
        LocalDate previous = claim.getRemindedOn();
        java.util.Optional<Integer> gap = settings.escalateAfter(sheetId);
        boolean escalate = !claim.isEscalated() && previous != null && gap.isPresent()
                && !previous.plusDays(gap.get()).isAfter(today);
        claim.setRemindedOn(today);
        if (escalate) claim.setEscalated(true);
        Claim saved = claims.saveAndFlush(claim);
        events.publishEvent(ClaimChanged.reminded(user, person.getName(), saved));
        if (escalate) events.publishEvent(ClaimChanged.escalated(user, person.getName(), saved));
        return saved;
    }

    /** Split {@code amount} (more than 0.00, less than the claim's amount) off an OPEN claim: the claim keeps the rest
     *  and loses any figure a statement bound it to; a new OPEN claim of the amount, with the same date and note, the
     *  no number (until settled), opened by the user and due by its date plus the terms in force then, records the number it was
     *  split from. Refused (403, nothing written) when the user's role may not open a claim; (409) when the claim is
     *  not OPEN, is deferred, is dated inside a closed period, or the amount is out of range. */
    @Transactional
    public Claim split(String sheetId, String user, long id, BigDecimal amount) {
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        // the new claim is opened by the user, so only a role that may open a claim splits one
        settings.requireMay(sheetId, user, "open");
        if (claim.getStatus() != ClaimStatus.OPEN) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a " + claim.getStatus() + " claim cannot be split");
        }
        if (claim.deferredOn(sheets.today(sheetId))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a deferred claim cannot be split");
        }
        periods.requireOpen(sheetId, claim.getDueBy());
        if (amount.signum() <= 0 || amount.compareTo(claim.getAmount()) >= 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a split is more than 0.00 and less than the claim's amount");
        }
        Rollup.Snapshot before = rollup.snapshot(sheetId);
        Person person = personOf(sheetId, claim.getPersonId());
        LocalDate on = claim.getDate();
        claim.setAmount(claim.getAmount().subtract(amount));
        claim.bind(false, null);
        Claim kept = claims.saveAndFlush(claim);
        Claim part = new Claim(sheetId, person.getId(), amount, on, claim.getNote(),
                dueByOf(sheetId, person, on));
        part.fixDueBy(part.getDueBy(), termsOf(sheetId, person));
        // a late entry when the period of the due-by it is fixed with is soft-closed
        part.setLateEntry(periods.softClosedOn(sheetId, part.getDueBy()));
        // the part is unnumbered until it is settled
        part.setStatus(ClaimStatus.OPEN);
        part.setOpenedBy(user);
        part.setSplitFrom(kept.getNumber());
        // a part of a claim already on the sheet keeps the rates that applied to it
        part.setAddedSeq(kept.getAddedSeq());
        // a claim split off another carries its tags
        part.setTags(kept.getTags());
        Claim saved = claims.saveAndFlush(part);
        logStatus(sheetId, user, person, saved);
        events.publishEvent(ClaimChanged.split(user, person.getName(), kept, saved.getNumber()));
        events.publishEvent(ClaimChanged.statusChanged(user, person.getName(), saved));
        rollup.audit(sheetId, user, before);
        return saved;
    }

    /** Part-settle an OPEN claim: {@code amount} is split off it exactly as {@link #split} does, and the new claim is
     *  settled at once by the user exactly as {@link #changeStatus} does (PENDING when the clerk limit says so). The
     *  four-eyes and proof rules are judged on the original claim (the new claim's opener is the user). A split or a
     *  settle that would be refused refuses the whole action, nothing written. The new claim is returned. */
    @Transactional
    public Claim partSettle(String sheetId, String user, long id, BigDecimal amount) {
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        settings.requireMay(sheetId, user, "settle");
        if (claim.getStatus() != ClaimStatus.OPEN) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a " + claim.getStatus() + " claim cannot be part-settled");
        }
        // four eyes, judged on the original: whoever opened or last edited it cannot settle part of it
        if (claim.openedOrEditedBy(user)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "the user who opened or last edited a claim cannot settle it");
        }
        // the proof rule, judged on the original
        requireProof(sheetId, claim);
        Claim part = split(sheetId, user, id, amount);
        // the store gave the new claim its place in the list on insert: read it back before it is changed again
        entities.refresh(part);
        return changeStatus(sheetId, user, part.getId(), ClaimStatus.SETTLED, null, true);
    }

    /** A steward approves a PENDING claim: it becomes SETTLED, its due fixed at its (live) figure now. Refused (403,
     *  nothing written) when the user is not a steward or opened or last edited the claim; (409) when it is not PENDING or is dated
     *  inside a closed period. */
    @Transactional
    public Claim approve(String sheetId, String user, long id) {
        Claim claim = pendingFor(sheetId, user, id);
        if (claim.openedOrEditedBy(user)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "the user who opened or last edited a claim cannot approve it");
        }
        requireProof(sheetId, claim);
        Rollup.Snapshot before = rollup.snapshot(sheetId);
        Person person = personOf(sheetId, claim.getPersonId());
        BigDecimal settledDue = figureOf(sheetId, person, claim);
        // an approved claim takes its number now, unless numbered before
        if (claim.getNumber() == null) number(sheetId, claim);
        claim.setStatus(ClaimStatus.SETTLED);
        claim.setSettledDue(settledDue);
        Claim saved = claims.saveAndFlush(claim);
        logStatus(sheetId, user, person, saved);
        events.publishEvent(ClaimChanged.approved(user, person.getName(), saved));
        notices.notifyWatchers(sheetId, user, person, saved.getNumber());
        rollup.audit(sheetId, user, before);
        return saved;
    }

    /** A steward reviews a REVIEW claim: it is OPEN, still unnumbered (CLAIM_REVIEWED, then CLAIM_OPENED); who
     *  opened it is kept. Refused (403, nothing written) when the user is not a steward; (409) when it is not REVIEW or
     *  is dated inside a closed period. */
    @Transactional
    public Claim review(String sheetId, String user, long id) {
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        periods.requireOpen(sheetId, claim.getDueBy());
        if (claim.getStatus() != ClaimStatus.REVIEW) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a " + claim.getStatus() + " claim is not in review");
        }
        if (settings.roleOf(sheetId, user) != Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "only a steward reviews a claim");
        }
        Rollup.Snapshot before = rollup.snapshot(sheetId);
        Person person = personOf(sheetId, claim.getPersonId());
        events.publishEvent(ClaimChanged.reviewed(user, person.getName(), claim));
        claim.setStatus(ClaimStatus.OPEN);
        Claim saved = claims.saveAndFlush(claim);
        logStatus(sheetId, user, person, saved);
        events.publishEvent(ClaimChanged.statusChanged(user, person.getName(), saved));
        rollup.audit(sheetId, user, before);
        return saved;
    }

    /** A steward assigns a REVIEW claim's review to a user name (trimmed), replacing any earlier one (REVIEW_ASSIGNED).
     *  Refused (400, nothing written) when the name is blank; (409) when the claim is not REVIEW; (403) when the user
     *  is not a steward. */
    @Transactional
    public Claim assignReview(String sheetId, String user, long id, String assignee) {
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        String name = assignee == null ? "" : assignee.trim();
        if (name.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a review is assigned to a user");
        }
        if (claim.getStatus() != ClaimStatus.REVIEW) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a " + claim.getStatus() + " claim is not in review");
        }
        if (settings.roleOf(sheetId, user) != Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "only a steward assigns a review");
        }
        Person person = personOf(sheetId, claim.getPersonId());
        claim.setReviewAssigned(name);
        Claim saved = claims.saveAndFlush(claim);
        events.publishEvent(ClaimChanged.reviewAssigned(user, person.getName(), saved));
        return saved;
    }

    /** Whether the claim's due is above the review threshold in force on its date (a due of n/a is within any). */
    private boolean aboveReview(String sheetId, Claim claim) {
        BigDecimal threshold = settings.reviewThreshold(sheetId, claim.getDate()).orElse(null);
        if (threshold == null) return false;
        BigDecimal due = figureOf(sheetId, personOf(sheetId, claim.getPersonId()), claim);
        return due != null && due.compareTo(threshold) > 0;
    }

    /** A steward rejects a PENDING claim with a reason: it is OPEN again, bound again by its person's latest statement if
     *  that statement included it. Refused (403, nothing written) when the user is not a steward; (409) when it is not
     *  PENDING or is dated inside a closed period; (400) without a reason. */
    @Transactional
    public Claim reject(String sheetId, String user, long id, String reason) {
        String why = reason == null ? "" : reason.trim().replaceAll("\\s+", " ");
        if (why.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a rejection needs a reason");
        Claim claim = pendingFor(sheetId, user, id);
        Rollup.Snapshot before = rollup.snapshot(sheetId);
        Person person = personOf(sheetId, claim.getPersonId());
        claim.setStatus(ClaimStatus.OPEN);
        Claim saved = claims.saveAndFlush(claim);
        logStatus(sheetId, user, person, saved);
        events.publishEvent(ClaimChanged.rejected(user, person.getName(), saved, why));
        rollup.audit(sheetId, user, before);
        return saved;
    }

    /** A steward moves a DRAFT, OPEN or PENDING claim to another person on the sheet: it keeps its date and, when
     *  numbered, takes the next number in the sequence it would be numbered in now (its old number never given again),
     *  loses any figure a statement bound it to, and is listed as its new person's newest claim. Refused (403, nothing
     *  written) when the user is not a steward; (409) when the claim is SETTLED or VOID, already that person's, dated
     *  inside a closed period, or dated after the new person's retirement. */
    @Transactional
    public Claim reassign(String sheetId, String user, long id, long toPersonId) {
        return reassign(sheetId, user, id, toPersonId, false);
    }

    /** Moves a claim as {@link #reassign(String, String, long, long)} does; when {@code sameAllowed} (moving selected
     *  claims together) a claim already that person's is moved to them again, listed as their newest claim. */
    @Transactional
    public Claim reassign(String sheetId, String user, long id, long toPersonId, boolean sameAllowed) {
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        // the permission matrix: which roles may move a claim (blank: a steward's only)
        settings.requireMay(sheetId, user, "reassign");
        if (claim.getStatus() != ClaimStatus.DRAFT && !claim.getStatus().isOpen()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a " + claim.getStatus() + " claim cannot move");
        }
        if (!sameAllowed && claim.getPersonId() == toPersonId) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the claim is already that person's");
        }
        periods.requireOpen(sheetId, claim.getDueBy());
        Person from = personOf(sheetId, claim.getPersonId());
        Person to = personOf(sheetId, toPersonId);
        requireNotRetired(to, claim.getDate());
        Rollup.Snapshot before = rollup.snapshot(sheetId);
        claim.reassign(to.getId(), claims.nextListed());
        // a numbered claim takes the next number in the sequence it would be numbered in now; its old one is retired
        if (claim.getNumber() != null) {
            if (claim.getNumberSeq() != null) {
                retired.save(new RetiredNumber(sheetId, claim.getNumberSeq(), claim.getNumberInSeq()));
            }
            number(sheetId, claim);
        }
        Claim saved = claims.saveAndFlush(claim);
        events.publishEvent(ClaimChanged.reassigned(user, from.getName(), to.getName(), saved));
        rollup.audit(sheetId, user, before);
        return saved;
    }

    /** A steward re-dates an OPEN or PENDING claim to {@code on}: its due-by stays as it was fixed, a figure a statement
     *  bound it to stays bound, and so does its period (it follows the due-by) and its number.
     *  Refused (403, nothing written) when the user is not a steward; (409) when the claim is not OPEN or PENDING, is
     *  due by a date inside a closed period, or the new date is after its person's retirement. */
    @Transactional
    public Claim redate(String sheetId, String user, long id, LocalDate on) {
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        if (settings.roleOf(sheetId, user) != Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "only a steward re-dates a claim");
        }
        if (!claim.getStatus().isOpen()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a " + claim.getStatus() + " claim cannot be re-dated");
        }
        // its period follows its due-by, which a re-date leaves as it is
        periods.requireOpen(sheetId, claim.getDueBy());
        Person person = personOf(sheetId, claim.getPersonId());
        requireNotRetired(person, on);
        Rollup.Snapshot before = rollup.snapshot(sheetId);
        LocalDate old = claim.getDate();
        claim.setDate(on);
        Claim saved = claims.saveAndFlush(claim);
        events.publishEvent(ClaimChanged.redated(user, person.getName(), saved, old));
        rollup.audit(sheetId, user, before);
        return saved;
    }

    /** A steward sets a DRAFT, OPEN or PENDING claim's due-by directly to {@code dueBy}: it stays as set (a holiday
     *  added later does not move it), and its overdue state, late charge, grace and period follow it
     *  (CLAIM_DUE_BY_SET). Refused (403, nothing written) when the user is not a steward; (409) when the claim is in
     *  any other status, or its old or new due-by is inside a closed period. */
    @Transactional
    public Claim setDueBy(String sheetId, String user, long id, LocalDate dueBy) {
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        if (settings.roleOf(sheetId, user) != Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "only a steward sets a claim's due-by");
        }
        if (claim.getStatus() != ClaimStatus.DRAFT && !claim.getStatus().isOpen()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a " + claim.getStatus() + " claim's due-by cannot be set");
        }
        // its period follows its due-by: neither the one it leaves nor the one it joins may be closed
        periods.requireOpen(sheetId, claim.getDueBy());
        periods.requireOpen(sheetId, dueBy);
        Person person = personOf(sheetId, claim.getPersonId());
        Rollup.Snapshot before = rollup.snapshot(sheetId);
        LocalDate old = claim.getDueBy();
        claim.setDueByDirectly(dueBy);
        Claim saved = claims.saveAndFlush(claim);
        events.publishEvent(ClaimChanged.dueBySet(user, person.getName(), saved, old));
        rollup.audit(sheetId, user, before);
        return saved;
    }

    /** Whether claims opened now are numbered within their period: the sheet's period-numbering-from setting is a date
     *  on or before its today. */
    private boolean periodNumbering(String sheetId) {
        LocalDate from = settings.periodNumberingFrom(sheetId).orElse(null);
        return from != null && !sheets.today(sheetId).isBefore(from);
    }

    /** A steward re-settles a SETTLED claim: its due is fixed again at the figure it would have today as an OPEN claim
     *  bound by no statement (today's rates, grades, floor and late charge). Refused (403, nothing written) when the
     *  user is not a steward; (409) when the claim is not SETTLED or is dated inside a closed period. */
    @Transactional
    public Claim resettle(String sheetId, String user, long id) {
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        if (settings.roleOf(sheetId, user) != Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "only a steward re-settles a claim");
        }
        if (claim.getStatus() != ClaimStatus.SETTLED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a " + claim.getStatus() + " claim cannot be re-settled");
        }
        periods.requireOpen(sheetId, claim.getDueBy());
        Rollup.Snapshot before = rollup.snapshot(sheetId);
        Person person = personOf(sheetId, claim.getPersonId());
        BigDecimal old = claim.getSettledDue();
        claim.setSettledDue(figures.openFigureOf(sheetId, person, claim));
        Claim saved = claims.saveAndFlush(claim);
        logStatus(sheetId, user, person, saved);
        events.publishEvent(ClaimChanged.resettled(user, person.getName(), saved, old));
        notices.notifyWatchers(sheetId, user, person, saved.getNumber());
        rollup.audit(sheetId, user, before);
        return saved;
    }

    /** Add a proof of {@code kind} (null: none chosen, a receipt) to a claim: its proofs count, and its count of the
     *  kind, go up by one. Refused (409, nothing written) when the claim is SETTLED or VOID, or dated inside a closed
     *  period. */
    @Transactional
    public Claim addProof(String sheetId, String user, long id, ProofKind kind) {
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        if (claim.getStatus() == ClaimStatus.SETTLED || claim.getStatus() == ClaimStatus.VOID) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a " + claim.getStatus() + " claim takes no proof");
        }
        periods.requireOpen(sheetId, claim.getDueBy());
        Person person = personOf(sheetId, claim.getPersonId());
        claim.addProof(kind == null ? ProofKind.RECEIPT : kind);
        Claim saved = claims.saveAndFlush(claim);
        events.publishEvent(ClaimChanged.proofAdded(user, person.getName(), saved, kind));
        return saved;
    }

    /** Comment on a claim, whatever its status: the text (trimmed) is kept with {@code user} and the sheet's today.
     *  Refused (400, nothing written) when the text is blank. */
    @Transactional
    public Claim comment(String sheetId, String user, long id, String text) {
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        String trimmed = text == null ? "" : text.trim();
        if (trimmed.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "an empty comment");
        Person person = personOf(sheetId, claim.getPersonId());
        comments.save(new ClaimComment(sheetId, claim.getId(), user, sheets.today(sheetId), trimmed));
        events.publishEvent(ClaimChanged.commentAdded(user, person.getName(), claim, trimmed));
        return claim;
    }

    /** Each claim's comment lines on the sheet, oldest first, by claim id. */
    @Transactional(readOnly = true)
    public java.util.Map<Long, List<String>> commentLines(String sheetId) {
        java.util.Map<Long, List<String>> byClaim = new java.util.HashMap<>();
        for (ClaimComment c : comments.findBySheetIdOrderByIdAsc(sheetId)) {
            byClaim.computeIfAbsent(c.getClaimId(), k -> new java.util.ArrayList<>()).add(c.line());
        }
        return byClaim;
    }

    /** One claim's comment lines, oldest first. */
    @Transactional(readOnly = true)
    public List<String> commentLines(String sheetId, long claimId) {
        return comments.findBySheetIdAndClaimIdOrderByIdAsc(sheetId, claimId).stream().map(ClaimComment::line).toList();
    }

    /** The largest amount a claim keeps (twelve digits, two of them decimals). */
    private static final BigDecimal MAX_AMOUNT = new BigDecimal("9999999999.99");

    /** Add a line to a DRAFT claim: the label (trimmed) with a quantity (at least 1) and a unit amount (two decimals);
     *  the claim's amount becomes its lines' quantities times their unit amounts, added up. Adding a line counts as
     *  editing the claim (its last editor is {@code user}). Refused (400, nothing written) when the label is blank, the
     *  quantity is below 1 or the unit amount negative or the total too large; (409) when the claim is not a DRAFT or
     *  is due inside a closed period; (423) while another user has its editor open. */
    @Transactional
    public Claim addLine(String sheetId, String user, long id, String label, int qty, BigDecimal unit) {
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        String trimmed = label == null ? "" : label.trim();
        if (trimmed.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a line needs a label");
        if (qty < 1) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a line's quantity is at least 1");
        if (unit.signum() < 0 || unit.scale() > 2) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a line's unit amount has two decimals");
        }
        if (claim.getStatus() != ClaimStatus.DRAFT) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a " + claim.getStatus() + " claim takes no line");
        }
        periods.requireOpen(sheetId, claim.getDueBy());
        requireNotLockedByOther(sheetId, user, claim);
        List<ClaimLine> itsLines = new java.util.ArrayList<>(lines.findBySheetIdAndClaimIdOrderByIdAsc(sheetId, claim.getId()));
        ClaimLine line = new ClaimLine(sheetId, claim.getId(), trimmed, qty, unit);
        itsLines.add(line);
        BigDecimal total = totalOf(itsLines);
        if (total.compareTo(MAX_AMOUNT) > 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "the claim's lines add up to too much");
        }
        Rollup.Snapshot before = rollup.snapshot(sheetId);
        Person person = personOf(sheetId, claim.getPersonId());
        lines.saveAndFlush(line);
        claim.setAmount(total);
        // adding a line counts as editing the claim (four eyes)
        claim.setEditedBy(user);
        Claim saved = claims.saveAndFlush(claim);
        events.publishEvent(ClaimChanged.lineAdded(user, person.getName(), saved, line));
        rollup.audit(sheetId, user, before);
        return saved;
    }

    /** The lines' quantities times their unit amounts, added up. */
    private static BigDecimal totalOf(List<ClaimLine> itsLines) {
        return itsLines.stream().map(ClaimLine::total).reduce(BigDecimal.ZERO.setScale(2), BigDecimal::add);
    }

    /** Each claim's lines as shown on the sheet, oldest first, by claim id. */
    @Transactional(readOnly = true)
    public java.util.Map<Long, List<String>> lineLines(String sheetId) {
        java.util.Map<Long, List<String>> byClaim = new java.util.HashMap<>();
        for (ClaimLine l : lines.findBySheetIdOrderByIdAsc(sheetId)) {
            byClaim.computeIfAbsent(l.getClaimId(), k -> new java.util.ArrayList<>()).add(l.line());
        }
        return byClaim;
    }

    /** One claim's lines as shown, oldest first. */
    @Transactional(readOnly = true)
    public List<String> lineLines(String sheetId, long claimId) {
        return lines.findBySheetIdAndClaimIdOrderByIdAsc(sheetId, claimId).stream().map(ClaimLine::line).toList();
    }

    /** Refused (409, nothing written) when the claim has no proof — or, while the sheet's proof kinds are set, no proof
     *  of one of the listed kinds — and its due is above the proof threshold in force on its date — its person's
     *  grade's (the grade in force on that date) when one is set, else the sheet's (a due of n/a is within any
     *  threshold; no threshold: none needed). */
    private void requireProof(String sheetId, Claim claim) {
        boolean lacking = claim.getProofs() == 0
                || settings.proofKinds(sheetId).stream().map(ProofKind::of).flatMap(java.util.Optional::stream)
                        .anyMatch(k -> claim.proofsOf(k) == 0);
        if (!lacking) return;
        Person person = personOf(sheetId, claim.getPersonId());
        BigDecimal threshold = settings.proofThreshold(sheetId, person == null ? null : person.gradeOn(claim.getDate()),
                claim.getDate()).orElse(null);
        if (threshold == null) return;
        BigDecimal due = figureOf(sheetId, person, claim);
        if (due != null && due.compareTo(threshold) > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a claim above the proof threshold needs a proof of each listed kind");
        }
    }

    /** Refused (409, nothing written) when the claim's note is empty and its due is above the note threshold in force on
     *  its date (a due of n/a is within any threshold; no threshold: none needed). */
    private void requireNote(String sheetId, Claim claim) {
        if (claim.getNote() != null && !claim.getNote().isBlank()) return;
        BigDecimal threshold = settings.noteThreshold(sheetId, claim.getDate()).orElse(null);
        if (threshold == null) return;
        BigDecimal due = figureOf(sheetId, personOf(sheetId, claim.getPersonId()), claim);
        if (due != null && due.compareTo(threshold) > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a claim above the note threshold needs a note");
        }
    }

    /** Write the claim's new status to its log: who, the sheet's today, and its due as computed now. */
    private void logStatus(String sheetId, String user, Person person, Claim claim) {
        log.save(new ClaimLogEntry(sheetId, claim.getId(), claim.getStatus(), user, sheets.today(sheetId),
                figureOf(sheetId, person, claim)));
    }

    /** Open a claim's editor for {@code user}: the claim is locked for every other user until the editor is saved or
     *  cancelled, or the sheet's today changes. Refused (409, nothing written) when the claim cannot be edited — it is
     *  not a DRAFT or is dated inside a closed period — or another user holds its lock. */
    @Transactional
    public Claim lock(String sheetId, String user, long id) {
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        if (claim.getStatus() != ClaimStatus.DRAFT) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a " + claim.getStatus() + " claim cannot be edited");
        }
        periods.requireOpen(sheetId, claim.getDueBy());
        requireNotLockedByOther(sheetId, user, claim);
        claim.lock(user, sheets.today(sheetId));
        return claims.saveAndFlush(claim);
    }

    /** Cancel {@code user}'s editor on a claim: the lock is released when they hold it (else nothing changes). */
    @Transactional
    public Claim unlock(String sheetId, String user, long id) {
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        if (user.equals(claim.lockedByOn(sheets.today(sheetId)))) {
            claim.unlock();
            return claims.saveAndFlush(claim);
        }
        return claim;
    }

    /** A change of the sheet's today releases every edit lock taken on another today. */
    @org.springframework.context.event.EventListener
    public void onTodayChanged(net.officefloor.hq.app.sheet.TodayChanged changed) {
        claims.releaseLocksNotOn(changed.sheetId(), sheets.today(changed.sheetId()));
    }

    /** Refused (409) when a user other than {@code user} holds the claim's edit lock. */
    private void requireNotLockedByOther(String sheetId, String user, Claim claim) {
        String holder = claim.lockedByOn(sheets.today(sheetId));
        if (holder != null && !holder.equals(user)) {
            throw new ResponseStatusException(HttpStatus.LOCKED, "the claim is being edited by " + holder);
        }
    }

    /** Each claim's status log lines on the sheet, oldest first, by claim id. */
    @Transactional(readOnly = true)
    public java.util.Map<Long, List<String>> logLines(String sheetId) {
        java.util.Map<Long, List<String>> byClaim = new java.util.HashMap<>();
        for (ClaimLogEntry e : log.findBySheetIdOrderByIdAsc(sheetId)) {
            byClaim.computeIfAbsent(e.getClaimId(), k -> new java.util.ArrayList<>()).add(e.line());
        }
        return byClaim;
    }

    /** One claim's status log lines, oldest first. */
    @Transactional(readOnly = true)
    public List<String> logLines(String sheetId, long claimId) {
        return log.findBySheetIdAndClaimIdOrderByIdAsc(sheetId, claimId).stream().map(ClaimLogEntry::line).toList();
    }

    /** The PENDING claim a steward, or its person's approver, decides on; refused otherwise. */
    private Claim pendingFor(String sheetId, String user, long id) {
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        periods.requireOpen(sheetId, claim.getDueBy());
        if (claim.getStatus() != ClaimStatus.PENDING) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a " + claim.getStatus() + " claim is not pending");
        }
        if (settings.roleOf(sheetId, user) != Role.STEWARD
                && !user.equals(personOf(sheetId, claim.getPersonId()).getApprover())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "only a steward or the person's approver approves or rejects a claim");
        }
        return claim;
    }

    /** Give a claim transferred to the sheet the next number there, as opening it there now would. */
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public void numberTransferred(String sheetId, Claim claim) {
        number(sheetId, claim);
    }

    /** Give a claim being settled its number: within its period (or the X sequence when its due-by is in no period)
     *  while the sheet's period-numbering-from setting is a date on or before its today; otherwise FY<yyyy>-<n>, the
     *  next number within the fiscal year of its due-by (counting from 1) of the sequence shared by the sheets of its
     *  tree (its ancestors and descendants). Taken under the sheet row's lock, so no number is given twice. */
    private void number(String sheetId, Claim claim) {
        if (!periodNumbering(sheetId)) {
            // the fiscal year of the date that places it in a period (its due-by), by the sheet's fiscal start month
            LocalDate on = claim.getDueBy() != null ? claim.getDueBy() : claim.getDate();
            int start = settings.fiscalStartMonth(sheetId);
            int fy = on.getMonthValue() >= start ? on.getYear() : on.getYear() - 1;
            int n = sheets.nextFiscalClaimNumber(sheetId, settings.tree(sheetId), fy);
            claim.numberInSequence("FY" + fy, n, "FY" + fy + "-" + n);
            return;
        }
        sheets.lock(sheetId);
        Period period = periods.containing(sheetId, claim.getDueBy()).orElse(null);
        String seq = period == null ? "X" : "P" + period.getId();
        String prefix = period == null ? "X" : period.getName();
        Integer last = claims.lastInSequence(sheetId, seq);
        Integer gone = retired.lastInSequence(sheetId, seq);
        int n = Math.max(last == null ? 0 : last, gone == null ? 0 : gone) + 1;
        claim.numberInSequence(seq, n, prefix + "-" + n);
    }

    /** The figure a claim shows and totals: the due fixed when it was settled; otherwise the figure its person's latest
     *  statement bound it to; otherwise its live due. Null when that figure is n/a. */
    public BigDecimal figureOf(String sheetId, Person person, Claim claim) {
        return figures.figureOf(sheetId, person, claim);
    }

    /** The sheet as it is now, as a claim's figure is worked out from it. */
    public ClaimFigures.Book live(String sheetId) {
        return figures.live(sheetId);
    }

    /** The figure under a claim's due: the due a statement bound it to, else its rate figure without its late charge. */
    public BigDecimal boundFigureOf(String sheetId, Person person, Claim claim) {
        return figures.boundFigureOf(sheetId, person, claim);
    }

    /** Whether a clerk settling the claim goes above the clerk limit in force on the claim's date — its person's grade's (their grade on the sheet's today) when set, else the sheet's (a steward settles anything). */
    private boolean aboveLimit(String sheetId, String user, Claim claim) {
        if (settings.roleOf(sheetId, user) == Role.STEWARD) return false;
        Person person = personOf(sheetId, claim.getPersonId());
        BigDecimal limit = settings.clerkLimit(sheetId, person == null ? null : person.gradeOn(sheets.today(sheetId)),
                claim.getDate()).orElse(null);
        if (limit == null) return false;
        BigDecimal due = figureOf(sheetId, person, claim);
        return due != null && due.compareTo(limit) > 0;
    }

    /** Refuse (409, nothing written) opening a claim whose person already has the sheet's maximum of OPEN or PENDING
     *  claims; no maximum when the setting is blank. */
    private void requireUnderMaxOpen(String sheetId, Claim claim) {
        java.util.Optional<Integer> max = settings.maxOpen(sheetId);
        if (max.isEmpty()) return;
        sheets.lock(sheetId);
        long open = claims.findBySheetIdAndPersonIdOrderByIdAsc(sheetId, claim.getPersonId()).stream()
                .filter(c -> !c.getId().equals(claim.getId()) && c.getStatus().isOpen())
                .count();
        if (open >= max.get()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "the person already has " + max.get() + " open claims");
        }
    }

    /** Whether a claim's figure is fixed — by settling or by a statement — rather than live. */
    public static boolean fixed(Claim claim) {
        return claim.getSettledDue() != null || claim.isStated();
    }

    /** Whether a claim keeps a fixed figure that is not n/a — settled at one, or bound to one by a statement. */
    public static boolean keepsFigure(Claim claim) {
        return claim.getSettledDue() != null
                || (claim.isStated() && claim.getStatedDue() != null);
    }

    /** The number a claim of {@code amount} corrects: for a correction (a negative amount), {@code corrects}, which must
     *  be the number of a SETTLED claim of the same person, and the correction may not exceed what remains of it — its
     *  amount less the corrections already made against it (VOID or DELETED ones, and the claim {@code selfId} being
     *  edited, left out) — refused (409, nothing written) otherwise; for any other claim none (null), whatever was given. */
    private String correctsOf(String sheetId, long personId, BigDecimal amount, String corrects, Long selfId) {
        if (amount.signum() >= 0) return null;
        if (corrects == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a correction must name the claim it corrects");
        }
        List<Claim> his = claims.findBySheetIdAndPersonIdOrderByIdAsc(sheetId, personId);
        Claim target = his.stream()
                .filter(c -> corrects.equals(c.getNumber()) && c.getStatus() == ClaimStatus.SETTLED)
                .findFirst().orElse(null);
        if (target == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a correction must name a SETTLED claim of the same person");
        }
        requireWithinRemains(his, amount, corrects, selfId);
        return corrects;
    }

    /** Refused (409, nothing written) when a correction of {@code amount} would exceed what remains of the claim
     *  numbered {@code corrects} among {@code his}: its amount less the corrections already made against it (VOID or
     *  DELETED ones, and the claim {@code selfId}, left out). */
    private static void requireWithinRemains(List<Claim> his, BigDecimal amount, String corrects, Long selfId) {
        Claim target = his.stream().filter(c -> corrects.equals(c.getNumber())).findFirst().orElse(null);
        if (target == null) return;
        BigDecimal remains = target.getAmount();
        for (Claim c : his) {
            if (!corrects.equals(c.getCorrects()) || !c.isCorrection()) continue;
            if (c.getStatus() == ClaimStatus.VOID || c.getStatus() == ClaimStatus.DELETED) continue;
            if (selfId != null && selfId.equals(c.getId())) continue;
            remains = remains.add(c.getAmount());
        }
        if (amount.negate().compareTo(remains) > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a correction may not exceed what remains of the claim it corrects (" + remains.max(BigDecimal.ZERO).setScale(2) + ")");
        }
    }

    /** Refused (409, nothing written) when the claim would be dated after its person's retirement date. */
    private static void requireNotRetired(Person person, LocalDate on) {
        if (person.retiredBefore(on)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "dated after the person's retirement");
        }
    }

    private Person personOf(String sheetId, long personId) {
        return people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
    }

    private LocalDate dateOr(String sheetId, String date) {
        if (date == null || date.isBlank()) return sheets.today(sheetId);
        try {
            return LocalDate.parse(date.trim());
        } catch (DateTimeParseException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "not a date");
        }
    }

    /** A claim's external reference as kept: trimmed, and none (null) when blank. */
    public static String refOf(String ref) {
        return ref == null || ref.isBlank() ? null : ref.trim();
    }

    /** A claim's tags as kept: the comma separated text's tags, each trimmed and lower-cased, blanks and repeats
     *  dropped, sorted. */
    public static List<String> tagsOf(String tags) {
        if (tags == null) return List.of();
        return java.util.Arrays.stream(tags.split(","))
                .map(t -> t.trim().toLowerCase(java.util.Locale.ROOT))
                .filter(t -> !t.isEmpty())
                .distinct().sorted().toList();
    }

    /** Every tag ever used on the sheet, sorted. */
    @Transactional(readOnly = true)
    public List<String> tagsUsed(String sheetId) {
        return sheetTags.findBySheetIdOrderByTagAsc(sheetId).stream().map(SheetTag::getTag).toList();
    }

    /** Keep {@code tags} among those used on the sheet. */
    private void remember(String sheetId, List<String> tags) {
        for (String t : tags) {
            if (!sheetTags.existsBySheetIdAndTag(sheetId, t)) sheetTags.saveAndFlush(new SheetTag(sheetId, t));
        }
    }

    /** Refused (409, nothing written) when another claim on the sheet than {@code self} uses {@code ref}, ignoring case. */
    private void requireRefFree(String sheetId, String ref, Long self) {
        if (ref == null) return;
        claims.findFirstBySheetIdAndRefKey(sheetId, Claim.keyOf(ref))
                .filter(c -> !c.getId().equals(self))
                .ifPresent(c -> {
                    throw new ResponseStatusException(HttpStatus.CONFLICT, "that reference is already used on the sheet");
                });
    }

    private static String noteOf(String note) {
        return note == null ? "" : note.trim();
    }
}
