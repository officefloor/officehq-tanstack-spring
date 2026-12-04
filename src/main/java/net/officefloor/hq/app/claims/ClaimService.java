package net.officefloor.hq.app.claims;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.access.AccessService;
import net.officefloor.hq.app.holidays.HolidayService;
import net.officefloor.hq.app.people.Person;
import net.officefloor.hq.app.people.PersonRepository;
import net.officefloor.hq.app.people.PersonWatch;
import net.officefloor.hq.app.people.PersonWatchRepository;
import net.officefloor.hq.app.periods.Period;
import net.officefloor.hq.app.periods.PeriodRepository;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetService;
import net.officefloor.hq.app.sheet.SheetSettings;
import net.officefloor.hq.app.sheet.TodayListener;
import net.officefloor.hq.app.voidreasons.VoidReasonService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** The claims people make on each sheet: added to a person, edited, listed newest first. */
@Service
public class ClaimService implements TodayListener {

    private final ClaimRepository claims;
    private final PersonRepository people;
    private final SheetService sheets;
    private final Audit audit;
    private final Dues dues;
    private final Rollup rollup;
    private final PeriodRepository periods;
    private final AccessService access;
    private final ClaimLogRepository log;
    private final SheetSettings settings;
    private final PersonWatchRepository watches;
    private final RetiredNumberRepository retired;
    private final HolidayService holidays;
    private final SheetTagRepository tags;
    private final VoidReasonService voidReasons;
    private final ClaimCommentRepository comments;
    private final ClaimLineRepository claimLines;

    public ClaimService(ClaimRepository claims, PersonRepository people, SheetService sheets, Audit audit,
            Dues dues, Rollup rollup, PeriodRepository periods, AccessService access, ClaimLogRepository log,
            SheetSettings settings, PersonWatchRepository watches, RetiredNumberRepository retired,
            HolidayService holidays, SheetTagRepository tags, VoidReasonService voidReasons,
            ClaimCommentRepository comments, ClaimLineRepository claimLines) {
        this.comments = comments;
        this.claimLines = claimLines;
        this.voidReasons = voidReasons;
        this.tags = tags;
        this.holidays = holidays;
        this.retired = retired;
        this.watches = watches;
        this.settings = settings;
        this.log = log;
        this.access = access;
        this.periods = periods;
        this.claims = claims;
        this.people = people;
        this.sheets = sheets;
        this.audit = audit;
        this.dues = dues;
        this.rollup = rollup;
    }

    @Transactional(readOnly = true)
    public List<Claim> list(String sheetId) {
        return claims.findBySheetIdOrderByListedDescIdDesc(sheetId);
    }

    /** The sheet's rollup totals as it is now (its due-total and overdue-total as its screen shows them). */
    @Transactional(readOnly = true)
    public SheetTotals totals(String sheetId, Map<Long, java.math.BigDecimal> cutTotals) {
        Rollup.Snapshot now = rollup.snapshot(sheetId);
        List<String> dueFigures = now.people().values().stream().map(Rollup.Figures::dueTotal)
                .filter(d -> !"n/a".equals(d)).toList();
        List<String> overdueFigures = now.people().values().stream().map(Rollup.Figures::overdueTotal).toList();
        List<String> settledFigures = now.people().values().stream().map(Rollup.Figures::settledTotal).toList();
        List<String> openFigures = now.people().values().stream().map(Rollup.Figures::openTotal).toList();
        List<String> cutFigures = now.people().keySet().stream()
                .map(id -> cutTotals.getOrDefault(id, java.math.BigDecimal.ZERO).setScale(2).toPlainString()).toList();
        return new SheetTotals(now.claimedTotal(), now.dueTotal(), now.overdueTotal(), dueFigures, overdueFigures,
                settledFigures, openFigures, cutFigures);
    }

    /** The sheet's claims as the screen sees them, newest first, each with its status log. */
    @Transactional(readOnly = true)
    public List<ClaimView> views(String sheetId) {
        Map<Long, List<ClaimLogEntry>> lines = log.findBySheetIdOrderByIdAsc(sheetId).stream()
                .collect(Collectors.groupingBy(ClaimLogEntry::getClaimId));
        Map<Long, List<ClaimComment>> said = comments.findBySheetIdOrderByIdAsc(sheetId).stream()
                .collect(Collectors.groupingBy(ClaimComment::getClaimId));
        Map<Long, List<ClaimLine>> items = claimLines.findBySheetIdOrderByIdAsc(sheetId).stream()
                .collect(Collectors.groupingBy(ClaimLine::getClaimId));
        LocalDate today = sheets.today(sheetId);
        return list(sheetId).stream()
                .map(c -> ClaimView.of(c, lines.getOrDefault(c.getId(), List.of()),
                        said.getOrDefault(c.getId(), List.of()), items.getOrDefault(c.getId(), List.of()),
                        today)).toList();
    }

    /** The claim as the screen sees it, with its status log. */
    @Transactional(readOnly = true)
    public ClaimView view(Claim claim) {
        return ClaimView.of(claim, log.findByClaimIdOrderByIdAsc(claim.getId()),
                comments.findByClaimIdOrderByIdAsc(claim.getId()),
                claimLines.findByClaimIdOrderByIdAsc(claim.getId()),
                sheets.today(claim.getSheetId()));
    }

    /**
     * Writes the claim's status log line for the status it has now: by the user, on the sheet's
     * today, with its due as computed at this moment (null when n/a).
     */
    private void logStatus(String user, Person person, Claim claim) {
        String sheetId = claim.getSheetId();
        LocalDate today = sheets.today(sheetId);
        BigDecimal due = dues.shown(sheetId, person, claim, today);
        log.save(new ClaimLogEntry(sheetId, claim.getId(), claim.getStatus(), user, today, due));
    }

    /**
     * A claim's due-by: the terms-th business day after its date (skipping Saturdays, Sundays and the
     * holidays on the sheet now), the terms being those in force on the day the claim is created.
     */
    private LocalDate dueByOf(String sheetId, Person person, LocalDate date) {
        return holidays.businessDaysAfter(sheetId, date, termsOf(sheetId, person));
    }

    /**
     * The terms a claim of the person's created now is fixed with: the first of the person's own
     * terms, the terms of the grade they have, the sheet's terms, each as in force on the sheet's
     * today (the day the claim is created), whatever the claim's date.
     */
    private int termsOf(String sheetId, Person person) {
        LocalDate created = sheets.today(sheetId);
        Integer own = person.termsOn(created);
        return own != null ? own : settings.termsFor(sheetId, person.gradeOn(created), created);
    }

    @Transactional
    public Claim add(String sheetId, String user, long personId, ClaimRequest request) {
        Person person = people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        LocalDate date = dateOf(sheetId, request);
        refuseIfRetired(person, date);
        // the claim belongs to the period of the due-by it would be fixed with
        LocalDate dueBy = dueByOf(sheetId, person, date);
        refuseIfClosed(sheetId, dueBy);
        Rollup.Snapshot before = rollup.snapshot(sheetId);
        BigDecimal amount = amountOf(request);
        String corrects = correctsOf(sheetId, personId, null, amount, request);
        String ref = refOf(sheetId, null, request);
        Claim claim = new Claim(sheetId, personId, amount, date, noteOf(request));
        claim.setCorrects(corrects);
        claim.setRef(ref);
        claim.setTags(tagsOf(request));
        // the due-by is fixed now: the terms in force for the person on that date, in business days after it
        claim.setDueBy(dueBy);
        claim.setTerms(termsOf(sheetId, person));
        claim.setListed(claims.lastListed(sheetId) + 1);
        // added while its period (the one containing its due-by) is soft-closed: a late entry
        claim.setLateEntry(periods.softClosedOn(sheetId, dueBy));
        Claim added = claims.saveAndFlush(claim);
        logStatus(user, person, added);
        keepTags(sheetId, added);
        record("CLAIM_ADDED", user, person, added, added.getNumber(),
                (added.getRef() == null ? "" : " ref=" + added.getRef())
                        + (added.getTags().isEmpty() ? "" : " tags=" + String.join(",", added.getTags())));
        if (added.isLateEntry()) {
            record("LATE_ENTRY", user, person, added);
        }
        rollup.recordChanges(sheetId, user, before);
        return added;
    }

    @Transactional
    public Claim update(String sheetId, String user, long claimId, ClaimRequest request) {
        return edit(sheetId, user, claimId, request, true);
    }

    /**
     * Changes a draft claim's amount from its row, under exactly the claim form's rules: its date,
     * note and correction stay as they are. Leaves any editor's lock as it is.
     */
    @Transactional
    public Claim updateAmount(String sheetId, String user, long claimId, String amount) {
        Claim claim = claims.lockByIdAndSheetId(claimId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        ClaimRequest request = new ClaimRequest(amount, claim.getDate().toString(), claim.getNote(),
                claim.getCorrects(), claim.getRef(), String.join(",", claim.getTags()));
        return edit(sheetId, user, claimId, request, false);
    }

    private Claim edit(String sheetId, String user, long claimId, ClaimRequest request, boolean releaseLock) {
        Claim claim = claims.lockByIdAndSheetId(claimId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        // only a draft can be edited: to change an open claim, void it and add a new one
        if (claim.getStatus() != ClaimStatus.DRAFT) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a " + claim.getStatus() + " claim cannot be edited; only a DRAFT can");
        }
        refuseIfLockedByOther(sheetId, user, claim);
        LocalDate date = dateOf(sheetId, request);
        // the due-by an edit leaves as it is decides the claim's period
        refuseIfClosed(sheetId, claim.getDueBy());
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        refuseIfRetired(person, date);
        BigDecimal amount = amountOf(request);
        // a claim with lines has their sum as its amount: an edit typing another one is refused
        if (claimLines.existsByClaimId(claim.getId()) && amount.compareTo(claim.getAmount()) != 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a claim with lines has their sum as its amount; it cannot be typed");
        }
        String corrects = correctsOf(sheetId, person.getId(), claim.getId(), amount, request);
        String ref = refOf(sheetId, claim.getId(), request);
        Rollup.Snapshot before = rollup.snapshot(sheetId);
        claim.set(amount, date, noteOf(request));
        claim.setCorrects(corrects);
        claim.setRef(ref);
        claim.setTags(tagsOf(request));
        // four eyes: the last editor may not settle or approve it
        claim.setEditedBy(user);
        // saving the editor releases its lock
        if (releaseLock) {
            claim.unlock();
        }
        Claim edited = claims.saveAndFlush(claim);
        keepTags(sheetId, edited);
        record("CLAIM_EDITED", user, person, edited);
        rollup.recordChanges(sheetId, user, before);
        return edited;
    }

    /**
     * Opens the claim's editor for the user: locks the claim for everyone else until the editor is
     * saved or cancelled, or the sheet's today changes. A claim that cannot be edited (not a draft,
     * or dated inside a closed period), or one another user's editor locks, is refused (409) and
     * takes no lock. The user's own lock is simply taken again.
     */
    @Transactional
    public Claim lock(String sheetId, String user, long claimId) {
        Claim claim = claims.lockByIdAndSheetId(claimId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        if (claim.getStatus() != ClaimStatus.DRAFT) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a " + claim.getStatus() + " claim cannot be edited; only a DRAFT can");
        }
        refuseIfClosed(sheetId, claim.getDueBy());
        refuseIfLockedByOther(sheetId, user, claim);
        claim.lock(user, sheets.today(sheetId));
        return claims.saveAndFlush(claim);
    }

    /** Cancels the user's editor on the claim: releases their lock (another user's lock is left). */
    @Transactional
    public Claim unlock(String sheetId, String user, long claimId) {
        Claim claim = claims.lockByIdAndSheetId(claimId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        if (user.equals(claim.lockHolderOn(sheets.today(sheetId)))) {
            claim.unlock();
            return claims.saveAndFlush(claim);
        }
        return claim;
    }

    /** A claim another user's open editor locks refuses this user's edit (423). */
    private void refuseIfLockedByOther(String sheetId, String user, Claim claim) {
        String holder = claim.lockHolderOn(sheets.today(sheetId));
        if (holder != null && !holder.equals(user)) {
            throw new ResponseStatusException(HttpStatus.LOCKED, "the claim is being edited by " + holder);
        }
    }

    /** A new today releases every edit lock on the sheet. */
    @Override
    public void todayChanged(String sheetId, String user, LocalDate today, LocalDate left) {
        claims.unlockAll(sheetId);
    }

    /**
     * Moves the claim to {@code next} when its status allows it; otherwise refuses (409) and
     * changes nothing. Opening records who opened it, and an edit who last edited it; either user's
     * settle is refused (403). A
     * clerk's settle of a claim whose due is above the sheet's clerk limit makes it PENDING
     * instead, for a steward to approve or reject.
     */
    @Transactional
    public Claim changeStatus(String sheetId, String user, long claimId, ClaimStatus next) {
        return changeStatus(sheetId, user, claimId, next, null);
    }

    /**
     * As above; a void gives {@code voidReason}, which while the sheet's list of void reasons is not
     * empty must be one on it (otherwise 400).
     */
    @Transactional
    public Claim changeStatus(String sheetId, String user, long claimId, ClaimStatus next, String voidReason) {
        return changeStatus(sheetId, user, claimId, next, voidReason, false);
    }

    /**
     * As above; {@code judgedElsewhere} skips the four-eyes rules and the proof rule, already judged
     * on the claim a part-settle split it from.
     */
    private Claim changeStatus(String sheetId, String user, long claimId, ClaimStatus next, String voidReason,
            boolean judgedElsewhere) {
        return changeStatus(sheetId, user, claimId, next, voidReason, judgedElsewhere, null, null);
    }

    /**
     * Settles the claim as of {@code on} (a day on or before the sheet's today): exactly as a settle,
     * but the frozen figure is {@code dueThen}, the claim's due as it stood at the end of that day
     * ({@link SettleAsOf}), and CLAIM_SETTLED gains on=&lt;date&gt; at its end.
     */
    @Transactional
    public Claim settleAsOf(String sheetId, String user, long claimId, LocalDate on, BigDecimal dueThen) {
        return changeStatus(sheetId, user, claimId, ClaimStatus.SETTLED, null, false, on, dueThen);
    }

    private Claim changeStatus(String sheetId, String user, long claimId, ClaimStatus next, String voidReason,
            boolean judgedElsewhere, LocalDate settleOn, BigDecimal dueThen) {
        Claim claim = claims.lockByIdAndSheetId(claimId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        // the permission matrix: who may open, settle or void
        switch (next) {
            case OPEN -> access.refuseUnlessAllowed(sheetId, user, "open", "open a claim");
            case SETTLED -> access.refuseUnlessAllowed(sheetId, user, "settle", "settle a claim");
            case VOID -> access.refuseUnlessAllowed(sheetId, user, "void", "void a claim");
            default -> { }
        }
        // a person flagged on the sheet's today: only a steward may open their claims
        if (next == ClaimStatus.OPEN && personOf(sheetId, claim).isFlaggedOn(sheets.today(sheetId))) {
            access.refuseUnlessSteward(sheetId, user, "open a claim of a flagged person");
        }
        refuseIfClosed(sheetId, claim.getDueBy());
        if (!claim.getStatus().canBecome(next)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a " + claim.getStatus() + " claim cannot become " + next);
        }
        // a claim deferred until a date after the sheet's today cannot be settled until that day
        if (next == ClaimStatus.SETTLED && claim.isDeferredOn(sheets.today(sheetId))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "the claim is deferred until " + claim.getDeferredUntil());
        }
        // four eyes: the user who opened a claim, or last edited it, may not also settle it
        if (!judgedElsewhere) {
            refuseFourEyes(user, claim, next);
        }
        boolean voidingSettled = next == ClaimStatus.VOID && claim.getStatus() == ClaimStatus.SETTLED;
        if (voidingSettled) {
            refuseUnlessVoidableSettled(sheetId, user, claim);
        }
        String reason = next == ClaimStatus.VOID ? voidReasons.requireFor(sheetId, voidReason) : null;
        Person person = personOf(sheetId, claim);
        // the due settling would fix — its figure with the late charge frozen in; a clerk's settle
        // of one above the sheet's clerk limit makes it PENDING instead
        if (next == ClaimStatus.OPEN) {
            refuseIfOverCap(sheetId, claim);
            refuseIfOverMaxOpen(sheetId, claim);
            refuseIfUnnoted(sheetId, claim, dues.shown(sheetId, person, claim, sheets.today(sheetId)));
        }
        BigDecimal due = null;
        if (next == ClaimStatus.OPEN && isOverReviewThreshold(sheetId, person, claim)) {
            // above the review threshold in force on its date: REVIEW, for a steward to open
            next = ClaimStatus.REVIEW;
        }
        if (next == ClaimStatus.SETTLED) {
            due = settleOn != null ? dueThen : dues.shown(sheetId, person, claim, sheets.today(sheetId));
            // a claim above the proof threshold needs a proof first, before the clerk limit is considered
            if (!judgedElsewhere) {
                refuseIfUnproven(sheetId, person, claim, due);
            }
            if (access.isOverLimit(sheetId, user,
                    person == null ? null : person.gradeOn(sheets.today(sheetId)), claim.getDate(), due)) {
                next = ClaimStatus.PENDING;
            }
        }
        Rollup.Snapshot before = rollup.snapshot(sheetId);
        // a voided claim keeps the number it had (never reused); its audit line carries it
        String number = claim.getNumber();
        claim.setStatus(next);
        if (next == ClaimStatus.OPEN) {
            // no number until it is settled
            claim.setOpenedBy(user);
        } else if (next == ClaimStatus.REVIEW) {
            // no number until it is settled
            claim.setOpenedBy(user);
        } else if (next == ClaimStatus.SETTLED) {
            // settling fixes the due: the figure it has now, kept whatever the rates do later
            claim.setSettledDue(due);
            // and gives the claim its number (one numbered before keeps it)
            numberIfNone(sheetId, claim);
            number = claim.getNumber();
        } else if (next == ClaimStatus.VOID) {
            claim.setVoidReason(reason);
        }
        Claim changed = claims.saveAndFlush(claim);
        logStatus(user, person, changed);
        String event = switch (next) {
            case OPEN -> "CLAIM_OPENED";
            case SETTLED -> "CLAIM_SETTLED";
            case PENDING -> "CLAIM_PENDING";
            case REVIEW -> "CLAIM_REVIEW";
            default -> "CLAIM_VOIDED";
        };
        String extra = next == ClaimStatus.SETTLED ? dueField(changed) + (settleOn != null ? " on=" + settleOn : "")
                : voidingSettled ? " reversed=" + (changed.getSettledDue() == null ? "n/a"
                        : changed.getSettledDue().toPlainString())
                : "";
        if (reason != null) {
            extra += " reason=" + reason;
        }
        record(event, user, person, changed, number, extra);
        if (next == ClaimStatus.SETTLED) {
            notifyWatchers(user, person, changed);
        }
        rollup.recordChanges(sheetId, user, before);
        return changed;
    }

    /**
     * Whether opening the claim sends it to REVIEW: its due (as shown now) is above the review
     * threshold in force on its date (none: no threshold; a due of n/a is within it).
     */
    private boolean isOverReviewThreshold(String sheetId, Person person, Claim claim) {
        BigDecimal threshold = settings.reviewThresholdOn(sheetId, claim.getDate());
        if (threshold == null) {
            return false;
        }
        BigDecimal due = dues.shown(sheetId, person, claim, sheets.today(sheetId));
        return due != null && due.compareTo(threshold) > 0;
    }

    /**
     * A steward reviews a REVIEW claim: it becomes OPEN (still with no number: it takes one when
     * settled), keeping the user who opened it, written as CLAIM_REVIEWED then CLAIM_OPENED. Not a steward:
     * 403; not REVIEW, or dated inside a closed period: 409.
     */
    @Transactional
    public Claim review(String sheetId, String user, long claimId) {
        Claim claim = claims.lockByIdAndSheetId(claimId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        access.refuseUnlessSteward(sheetId, user, "review a claim");
        refuseIfClosed(sheetId, claim.getDueBy());
        if (claim.getStatus() != ClaimStatus.REVIEW) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a " + claim.getStatus() + " claim is not in review");
        }
        Person person = personOf(sheetId, claim);
        Rollup.Snapshot before = rollup.snapshot(sheetId);
        claim.setStatus(ClaimStatus.OPEN);
        Claim changed = claims.saveAndFlush(claim);
        logStatus(user, person, changed);
        record("CLAIM_REVIEWED", user, person, changed, null, "");
        record("CLAIM_OPENED", user, person, changed, changed.getNumber(), "");
        rollup.recordChanges(sheetId, user, before);
        return changed;
    }

    /**
     * A steward assigns a REVIEW claim's review to a user (trimmed), written as REVIEW_ASSIGNED
     * ending user=&lt;user&gt;. Not a steward: 403; a blank user: 400; not REVIEW: 409.
     */
    @Transactional
    public Claim assignReview(String sheetId, String user, long claimId, String assignee) {
        Claim claim = claims.lockByIdAndSheetId(claimId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        access.refuseUnlessSteward(sheetId, user, "assign a claim's review");
        String to = assignee == null ? "" : assignee.strip();
        if (to.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a user to assign the review to is required");
        }
        if (claim.getStatus() != ClaimStatus.REVIEW) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a " + claim.getStatus() + " claim is not in review");
        }
        Person person = personOf(sheetId, claim);
        claim.setReviewAssignee(to);
        Claim assigned = claims.saveAndFlush(claim);
        record("REVIEW_ASSIGNED", user, person, assigned, assigned.getNumber(), " user=" + to);
        return assigned;
    }

    /**
     * Defers an OPEN claim until a date after the sheet's today: until the sheet's today reaches it
     * the claim counts in no total, is not overdue, cannot be settled and is left unbound by a
     * statement. Not a date: 400; not OPEN, dated inside a closed period, or a date not after
     * today: 409.
     */
    @Transactional
    public Claim defer(String sheetId, String user, long claimId, String until) {
        String text = until == null ? "" : until.strip();
        LocalDate date;
        try {
            date = LocalDate.parse(text);
        } catch (DateTimeParseException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "not a date: " + text);
        }
        Claim claim = claims.lockByIdAndSheetId(claimId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        refuseIfClosed(sheetId, claim.getDueBy());
        if (claim.getStatus() != ClaimStatus.OPEN) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a " + claim.getStatus() + " claim cannot be deferred; only an OPEN one can");
        }
        if (!date.isAfter(sheets.today(sheetId))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a claim can only be deferred to a date after today");
        }
        Person person = personOf(sheetId, claim);
        Rollup.Snapshot before = rollup.snapshot(sheetId);
        claim.setDeferredUntil(date);
        Claim deferred = claims.saveAndFlush(claim);
        record("CLAIM_DEFERRED", user, person, deferred, deferred.getNumber(), " until=" + date);
        rollup.recordChanges(sheetId, user, before);
        return deferred;
    }

    /**
     * Shares a claim with another person on the sheet: they hold the percent given (two decimals, more
     * than 0.00) of its due, and the claim's own person keeps the rest. Written as CLAIM_SHARED ending
     * with=&lt;person&gt; share=&lt;share&gt;. A bad share or no such person: 400; the claim's own person, a
     * person already holding a share, or shares totalling more than 100.00: 409; a SETTLED, VOID or
     * DELETED claim: 409.
     */
    @Transactional
    public Claim share(String sheetId, String user, long claimId, ShareRequest request) {
        String text = request.share() == null ? "" : request.share().strip();
        if (!text.matches("\\d+(\\.\\d{1,2})?")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a share is a percent with up to two decimals");
        }
        BigDecimal share = new BigDecimal(text).setScale(2, RoundingMode.UNNECESSARY);
        if (share.signum() <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a share must be more than 0.00");
        }
        if (request.personId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "choose a person");
        }
        Claim claim = claims.lockByIdAndSheetId(claimId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        Person holder = people.findByIdAndSheetId(request.personId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "no such person"));
        ClaimStatus status = claim.getStatus();
        if (status == ClaimStatus.SETTLED || status == ClaimStatus.VOID || status == ClaimStatus.DELETED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a settled, void or deleted claim cannot be shared");
        }
        if (holder.getId().equals(claim.getPersonId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the claim's own person cannot hold a share");
        }
        List<Claim.Share> held = claim.getShares();
        if (held.stream().anyMatch(s -> s.personId() == holder.getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the person already holds a share");
        }
        BigDecimal total = held.stream().map(Claim.Share::share).reduce(share, BigDecimal::add);
        if (total.compareTo(BigDecimal.valueOf(100)) > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "shares cannot total more than 100.00");
        }
        Person person = personOf(sheetId, claim);
        Rollup.Snapshot before = rollup.snapshot(sheetId);
        claim.addShare(holder.getId(), share);
        Claim shared = claims.saveAndFlush(claim);
        record("CLAIM_SHARED", user, person, shared, shared.getNumber(),
                " with=" + holder.getName() + " share=" + share.toPlainString());
        rollup.recordChanges(sheetId, user, before);
        return shared;
    }

    /**
     * Comments on a claim, in any status: kept with the user and the sheet's today, and written as
     * COMMENT_ADDED ending text=&lt;text&gt;. A blank comment: 400.
     */
    @Transactional
    public Claim comment(String sheetId, String user, long claimId, String text) {
        String said = text == null ? "" : text.strip();
        if (said.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a comment cannot be empty");
        }
        Claim claim = claims.lockByIdAndSheetId(claimId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        Person person = personOf(sheetId, claim);
        comments.saveAndFlush(new ClaimComment(sheetId, claim.getId(), user, sheets.today(sheetId), said));
        record("COMMENT_ADDED", user, person, claim, claim.getNumber(), " text=" + said);
        return claim;
    }

    /**
     * Adds a line to a DRAFT claim: a label (not blank), a whole quantity of at least 1 and a unit
     * amount with up to two decimals (kept with two). The claim's amount becomes the sum of its lines'
     * quantities times their unit amounts, and adding the line counts as editing it. Written as
     * CLAIM_LINE_ADDED, with the new amount, ending label=&lt;label&gt; qty=&lt;qty&gt; unit=&lt;unit&gt;.
     * A bad label, quantity or unit amount: 400; not a DRAFT or its due-by in a closed period: 409;
     * locked by another user's editor: 423.
     */
    @Transactional
    public Claim addLine(String sheetId, String user, long claimId, LineRequest request) {
        String label = request.label() == null ? "" : request.label().strip();
        if (label.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a line needs a label");
        }
        String qtyText = request.qty() == null ? "" : request.qty().strip();
        if (!qtyText.matches("\\d{1,9}") || Integer.parseInt(qtyText) < 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a line's quantity is a whole number, at least 1");
        }
        int qty = Integer.parseInt(qtyText);
        String unitText = request.unit() == null ? "" : request.unit().strip();
        if (!unitText.matches("\\d{1,13}(\\.\\d{0,2})?|\\.\\d{1,2}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "a line's unit amount is a number with up to two decimals");
        }
        BigDecimal unit = new BigDecimal(unitText).setScale(2, RoundingMode.UNNECESSARY);
        Claim claim = claims.lockByIdAndSheetId(claimId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        if (claim.getStatus() != ClaimStatus.DRAFT) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a " + claim.getStatus() + " claim cannot take a line; only a DRAFT can");
        }
        refuseIfClosed(sheetId, claim.getDueBy());
        refuseIfLockedByOther(sheetId, user, claim);
        Person person = personOf(sheetId, claim);
        Rollup.Snapshot before = rollup.snapshot(sheetId);
        claimLines.saveAndFlush(new ClaimLine(sheetId, claim.getId(), label, qty, unit));
        BigDecimal amount = claimLines.findByClaimIdOrderByIdAsc(claim.getId()).stream()
                .map(ClaimLine::total).reduce(BigDecimal.ZERO, BigDecimal::add).setScale(2, RoundingMode.UNNECESSARY);
        claim.setAmount(amount);
        // four eyes: adding a line is an edit, so the user may not settle or approve it
        claim.setEditedBy(user);
        Claim lined = claims.saveAndFlush(claim);
        record("CLAIM_LINE_ADDED", user, person, lined, lined.getNumber(),
                " label=" + label + " qty=" + qty + " unit=" + unit.toPlainString());
        rollup.recordChanges(sheetId, user, before);
        return lined;
    }

    /**
     * Reminds an OPEN or PENDING claim: writes REMIND and keeps the sheet's today as its reminded
     * date; when the previous reminder was at least the sheet's escalation gap before today, and the
     * claim was never escalated, also writes ESCALATE (once per claim ever). A claim in any other status, or one already reminded on the sheet's today: 409.
     */
    @Transactional
    public Claim remind(String sheetId, String user, long claimId) {
        Claim claim = claims.lockByIdAndSheetId(claimId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        if (!claim.getStatus().isOpen()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a " + claim.getStatus() + " claim cannot be reminded; only an OPEN or PENDING one can");
        }
        LocalDate today = sheets.today(sheetId);
        if (today.equals(claim.getRemindedOn())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the claim was already reminded today");
        }
        Person person = personOf(sheetId, claim);
        LocalDate previous = claim.getRemindedOn();
        Integer gap = settings.escalateAfter(sheetId);
        // escalated once ever: reminded at least the escalation gap after its previous reminder
        boolean escalate = gap != null && previous != null && !claim.isEscalated()
                && !previous.plusDays(gap).isAfter(today);
        claim.setRemindedOn(today);
        if (escalate) {
            claim.setEscalated(true);
        }
        Claim reminded = claims.saveAndFlush(claim);
        record("REMIND", user, person, reminded);
        if (escalate) {
            record("ESCALATE", user, person, reminded);
        }
        return reminded;
    }

    /**
     * Holds an OPEN or PENDING claim, or releases it when held: a hold no longer takes it out
     * of any total; written as CLAIM_HELD or
     * CLAIM_RELEASED. Any other status: 409.
     */
    @Transactional
    public Claim toggleHold(String sheetId, String user, long claimId) {
        Claim claim = claims.lockByIdAndSheetId(claimId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        if (!claim.getStatus().isOpen()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a " + claim.getStatus() + " claim cannot be held or released; only an OPEN or PENDING one can");
        }
        Person person = personOf(sheetId, claim);
        Rollup.Snapshot before = rollup.snapshot(sheetId);
        boolean hold = !claim.isHeld();
        claim.setHeldOn(hold ? sheets.today(sheetId) : null);
        Claim saved = claims.saveAndFlush(claim);
        record(hold ? "CLAIM_HELD" : "CLAIM_RELEASED", user, person, saved);
        rollup.recordChanges(sheetId, user, before);
        return saved;
    }

    /**
     * A steward waives an OPEN or PENDING claim's late charge: from then on it bears none, whatever
     * its overdue state; written as CLAIM_WAIVED. Not a steward: 403; any other status, or a claim
     * already waived: 409.
     */
    @Transactional
    public Claim waive(String sheetId, String user, long claimId) {
        Claim claim = claims.lockByIdAndSheetId(claimId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        access.refuseUnlessSteward(sheetId, user, "waive a claim's late charge");
        if (!claim.getStatus().isOpen()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a " + claim.getStatus() + " claim's late charge cannot be waived; only an OPEN or PENDING one's can");
        }
        if (claim.isWaived()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the claim's late charge was already waived");
        }
        Person person = personOf(sheetId, claim);
        Rollup.Snapshot before = rollup.snapshot(sheetId);
        claim.setWaivedOn(sheets.today(sheetId));
        Claim waived = claims.saveAndFlush(claim);
        record("CLAIM_WAIVED", user, person, waived);
        rollup.recordChanges(sheetId, user, before);
        return waived;
    }

    /**
     * Splits an amount off an OPEN claim: the claim keeps the rest of its amount and loses any figure
     * a statement bound it to; a new OPEN claim of the same person with the split-off amount, the same
     * date and note, no number (it takes one when settled), opened by the user, its due-by fixed now from the terms in force
     * on its date and split from the original's number, is listed as the person's newest. Not an
     * amount with up to two decimals: 400; a user whose role may not open a claim: 403; not OPEN
     * (or deferred), dated inside a closed period, or an amount not more than 0.00 and less than the
     * claim's: 409.
     */
    @Transactional
    public Claim split(String sheetId, String user, long claimId, String amountText) {
        String text = amountText == null ? "" : amountText.strip();
        BigDecimal amount;
        try {
            amount = new BigDecimal(text);
            if (amount.scale() > 2) {
                throw new NumberFormatException();
            }
            amount = amount.setScale(2, RoundingMode.UNNECESSARY);
        } catch (NumberFormatException | ArithmeticException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "not an amount: " + text);
        }
        // the new claim is opened by the user: only a role that may open a claim may split one
        access.refuseUnlessAllowed(sheetId, user, "open", "split a claim");
        Claim claim = claims.lockByIdAndSheetId(claimId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        refuseIfClosed(sheetId, claim.getDueBy());
        LocalDate today = sheets.today(sheetId);
        if (claim.getStatus() != ClaimStatus.OPEN || claim.isDeferredOn(today)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "only an OPEN claim that is not deferred can be split");
        }
        if (amount.signum() <= 0 || amount.compareTo(claim.getAmount()) >= 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "the amount split off must be more than 0.00 and less than the claim's amount");
        }
        Person person = personOf(sheetId, claim);
        Rollup.Snapshot before = rollup.snapshot(sheetId);
        claim.setAmount(claim.getAmount().subtract(amount));
        claim.unbind();
        Claim kept = claims.saveAndFlush(claim);

        Claim part = new Claim(sheetId, person.getId(), amount, claim.getDate(), claim.getNote());
        // the part's due-by is fixed now, from the terms of its person in force today
        int partTerms = termsOf(sheetId, person);
        part.setDueBy(holidays.businessDaysAfter(sheetId, claim.getDate(), partTerms));
        part.setTerms(partTerms);
        part.setListed(claims.lastListed(sheetId) + 1);
        part.setStatus(ClaimStatus.OPEN);
        part.setOpenedBy(user);
        part.setSplitFrom(kept.getNumber());
        // a split carries the original's tags
        part.setTags(kept.getTags());
        // a split is judged by the original claim alone: the part is a late entry when the original is
        part.setLateEntry(kept.isLateEntry());
        Claim added = claims.saveAndFlush(part);
        logStatus(user, person, added);

        record("CLAIM_SPLIT", user, person, kept, kept.getNumber(),  " into=" + (added.getNumber() == null ? "" : added.getNumber()));
        record("CLAIM_OPENED", user, person, added);
        rollup.recordChanges(sheetId, user, before);
        return added;
    }

    /** Four eyes: the user who opened a claim, or last edited it, may not also settle it (403). */
    private void refuseFourEyes(String user, Claim claim, ClaimStatus next) {
        if (next == ClaimStatus.SETTLED && user.equals(claim.getOpenedBy())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "a claim cannot be settled by the user who opened it");
        }
        if (next == ClaimStatus.SETTLED && user.equals(claim.getEditedBy())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "a claim cannot be settled by the user who last edited it");
        }
    }

    /**
     * Part-settles an OPEN claim: splits the amount off exactly as {@link #split} does, then settles
     * the new claim at once as the user, exactly as a settle does (PENDING when the clerk limit says
     * so). The four-eyes rules and the proof rule are judged on the original claim. Any refusal of
     * the split or the settle refuses the whole action and changes nothing.
     */
    @Transactional
    public Claim settlePart(String sheetId, String user, long claimId, String amountText) {
        access.refuseUnlessAllowed(sheetId, user, "settle", "settle a claim");
        Claim original = claims.lockByIdAndSheetId(claimId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        refuseFourEyes(user, original, ClaimStatus.SETTLED);
        if (original.getStatus() == ClaimStatus.OPEN) {
            Person person = personOf(sheetId, original);
            refuseIfUnproven(sheetId, person, original, dues.shown(sheetId, person, original, sheets.today(sheetId)));
        }
        Claim part = split(sheetId, user, claimId, amountText);
        return changeStatus(sheetId, user, part.getId(), ClaimStatus.SETTLED, null, true);
    }

    /**
     * A steward moves a DRAFT, OPEN or PENDING claim to another person on the sheet: it keeps its
     * date but takes the next number in its sequence (a draft has none), the old one retired, loses any figure a statement bound it to (live again until its new person's
     * next statement), and is listed as its new person's newest claim. Not a steward: 403; settled,
     * voided, already that person's, or dated inside a closed period: 409; the new person retired on
     * its date: 422.
     */
    @Transactional
    public Claim reassign(String sheetId, String user, long claimId, long toPersonId) {
        return reassign(sheetId, user, claimId, toPersonId, false);
    }

    /**
     * As {@link #reassign(String, String, long, long)}; when {@code sameAllowed} (a bulk move) a claim
     * already the person's is moved to them again (relisted as their newest) rather than refused.
     */
    @Transactional
    public Claim reassign(String sheetId, String user, long claimId, long toPersonId, boolean sameAllowed) {
        access.refuseUnlessAllowed(sheetId, user, "reassign", "reassign a claim");
        Claim claim = claims.lockByIdAndSheetId(claimId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        refuseIfClosed(sheetId, claim.getDueBy());
        ClaimStatus status = claim.getStatus();
        if (status != ClaimStatus.DRAFT && !status.isOpen()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a " + status + " claim cannot be reassigned");
        }
        Person from = personOf(sheetId, claim);
        Person to = people.findByIdAndSheetId(toPersonId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        if (!sameAllowed && from.getId().equals(to.getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the claim is already that person's");
        }
        refuseIfRetired(to, claim.getDate());
        Rollup.Snapshot before = rollup.snapshot(sheetId);
        claim.reassign(to.getId());
        claim.setListed(claims.lastListed(sheetId) + 1);
        renumber(sheetId, claim);
        Claim moved = claims.saveAndFlush(claim);
        record("CLAIM_REASSIGNED", user, to, moved, moved.getNumber(),
                " from=" + from.getName() + " to=" + to.getName());
        rollup.recordChanges(sheetId, user, before);
        return moved;
    }

    /**
     * A steward re-dates an OPEN or PENDING claim: its due-by stays as it was fixed, a figure a
     * statement bound it to stays bound, and so its period (the one containing its due-by) and
     * number stay as they were. Not a date: 400; not a steward: 403; not OPEN or PENDING, or its
     * due-by inside a closed period: 409; a new date after the person's retirement: 422.
     */
    @Transactional
    public Claim redate(String sheetId, String user, long claimId, String dateText) {
        String text = dateText == null ? "" : dateText.strip();
        LocalDate date;
        try {
            date = LocalDate.parse(text);
        } catch (DateTimeParseException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "not a date: " + text);
        }
        access.refuseUnlessSteward(sheetId, user, "re-date a claim");
        Claim claim = claims.lockByIdAndSheetId(claimId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        if (!claim.getStatus().isOpen()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a " + claim.getStatus() + " claim cannot be re-dated; only an OPEN or PENDING one can");
        }
        // the claim's period follows its due-by, which a re-date leaves as it is
        refuseIfClosed(sheetId, claim.getDueBy());
        Person person = personOf(sheetId, claim);
        refuseIfRetired(person, date);
        LocalDate old = claim.getDate();
        Rollup.Snapshot before = rollup.snapshot(sheetId);
        claim.redate(date);
        Claim redated = claims.saveAndFlush(claim);
        record("CLAIM_REDATED", user, person, redated, redated.getNumber(), " old=" + old + " new=" + date);
        rollup.recordChanges(sheetId, user, before);
        return redated;
    }

    /**
     * A steward sets a DRAFT, OPEN or PENDING claim's due-by directly: it stays as set (a holiday
     * added later does not move it), and overdue, the late charge, grace and its period follow it.
     * Written as CLAIM_DUE_BY_SET ending old=&lt;old due-by&gt; new=&lt;new&gt;. Not a date: 400; not
     * a steward: 403; any other status, or its old or new due-by inside a closed period: 409.
     */
    @Transactional
    public Claim setDueBy(String sheetId, String user, long claimId, String dateText) {
        String text = dateText == null ? "" : dateText.strip();
        LocalDate dueBy;
        try {
            dueBy = LocalDate.parse(text);
        } catch (DateTimeParseException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "not a date: " + text);
        }
        access.refuseUnlessSteward(sheetId, user, "set a claim's due-by");
        Claim claim = claims.lockByIdAndSheetId(claimId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        if (claim.getStatus() != ClaimStatus.DRAFT && !claim.getStatus().isOpen()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a " + claim.getStatus()
                    + " claim's due-by cannot be set; only a DRAFT, OPEN or PENDING one's can");
        }
        refuseIfClosed(sheetId, claim.getDueBy());
        refuseIfClosed(sheetId, dueBy);
        Person person = personOf(sheetId, claim);
        LocalDate old = claim.getDueBy();
        Rollup.Snapshot before = rollup.snapshot(sheetId);
        claim.fixDueBy(dueBy);
        Claim set = claims.saveAndFlush(claim);
        record("CLAIM_DUE_BY_SET", user, person, set, set.getNumber(), " old=" + old + " new=" + dueBy);
        rollup.recordChanges(sheetId, user, before);
        return set;
    }

    /**
     * A steward, or the approver of its person, approves a PENDING claim: it becomes SETTLED, its due (live figure and late
     * charge) frozen now. Not PENDING: 409; not a steward, or the user who opened or last edited it: 403.
     */
    @Transactional
    public Claim approve(String sheetId, String user, long claimId) {
        Claim claim = pending(sheetId, claimId);
        refuseUnlessStewardOrApprover(sheetId, user, claim, "approve a claim");
        if (user.equals(claim.getOpenedBy())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "a claim cannot be approved by the user who opened it");
        }
        if (user.equals(claim.getEditedBy())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "a claim cannot be approved by the user who last edited it");
        }
        Person person = personOf(sheetId, claim);
        BigDecimal due = dues.shown(sheetId, person, claim, sheets.today(sheetId));
        refuseIfUnproven(sheetId, person, claim, due);
        Rollup.Snapshot before = rollup.snapshot(sheetId);
        claim.setStatus(ClaimStatus.SETTLED);
        claim.setSettledDue(due);
        // approval settles it: it takes its number now (one numbered before keeps it)
        numberIfNone(sheetId, claim);
        Claim changed = claims.saveAndFlush(claim);
        logStatus(user, person, changed);
        record("CLAIM_APPROVED", user, person, changed, changed.getNumber(), dueField(changed));
        notifyWatchers(user, person, changed);
        rollup.recordChanges(sheetId, user, before);
        return changed;
    }

    /**
     * Marks the given claims as settled (or made PENDING) by the sheet's next bulk settle batch and
     * records BATCH_SETTLED with the batch number, how many claims are in it and the frozen dues of
     * those SETTLED added up (none given: no batch, nothing recorded).
     */
    @Transactional
    public void markSettleBatch(String sheetId, String user, List<Long> claimIds) {
        if (claimIds.isEmpty()) {
            return;
        }
        long batch = sheets.takeSettleBatch(sheetId);
        BigDecimal total = BigDecimal.ZERO;
        for (Long id : claimIds) {
            Claim c = claims.lockByIdAndSheetId(id, sheetId).orElse(null);
            if (c == null) {
                continue;
            }
            c.setSettleBatch(batch);
            claims.saveAndFlush(c);
            if (c.getStatus() == ClaimStatus.SETTLED && c.getSettledDue() != null) {
                total = total.add(c.getSettledDue());
            }
        }
        audit.recordOnCommit("BATCH_SETTLED sheet=" + sheetId + " by=" + user + " batch=" + batch
                + " count=" + claimIds.size() + " total=" + total.setScale(2, RoundingMode.HALF_UP).toPlainString());
    }

    /**
     * A steward, or the approver of its person, rejects a PENDING claim with a reason: it is OPEN again, bound again by the last
     * statement if that statement bound it. Not PENDING: 409; not a steward: 403; no reason: 400.
     */
    @Transactional
    public Claim reject(String sheetId, String user, long claimId, String reason) {
        String why = reason == null ? "" : reason.strip();
        if (why.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a rejection needs a reason");
        }
        Claim claim = pending(sheetId, claimId);
        refuseUnlessStewardOrApprover(sheetId, user, claim, "reject a claim");
        Person person = personOf(sheetId, claim);
        Rollup.Snapshot before = rollup.snapshot(sheetId);
        claim.setStatus(ClaimStatus.OPEN);
        // back to OPEN, it is no longer settled by the batch that made it PENDING
        claim.setSettleBatch(null);
        Claim changed = claims.saveAndFlush(claim);
        logStatus(user, person, changed);
        record("CLAIM_REJECTED", user, person, changed, changed.getNumber(), " reason=" + why);
        rollup.recordChanges(sheetId, user, before);
        return changed;
    }

    /**
     * A steward re-settles a SETTLED claim: its fixed due becomes the figure it would have today as
     * an OPEN claim bound by no statement (today's rates, grades, floor and late charge). Not a
     * steward: 403; not SETTLED, or dated inside a closed period: 409.
     */
    @Transactional
    public Claim resettle(String sheetId, String user, long claimId) {
        access.refuseUnlessSteward(sheetId, user, "re-settle a claim");
        Claim claim = claims.lockByIdAndSheetId(claimId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        refuseIfClosed(sheetId, claim.getDueBy());
        if (claim.getStatus() != ClaimStatus.SETTLED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a " + claim.getStatus() + " claim cannot be re-settled; only a SETTLED one can");
        }
        Person person = personOf(sheetId, claim);
        BigDecimal old = claim.getSettledDue();
        BigDecimal due = dues.asOpenUnbound(sheetId, person, claim, sheets.today(sheetId));
        Rollup.Snapshot before = rollup.snapshot(sheetId);
        claim.setSettledDue(due);
        Claim changed = claims.saveAndFlush(claim);
        logStatus(user, person, changed);
        record("CLAIM_RESETTLED", user, person, changed, changed.getNumber(),
                " old=" + (old == null ? "n/a" : old.toPlainString())
                        + " new=" + (due == null ? "n/a" : due.toPlainString()));
        notifyWatchers(user, person, changed);
        rollup.recordChanges(sheetId, user, before);
        return changed;
    }

    /**
     * Deletes a DRAFT claim: it becomes DELETED, counts nowhere and cannot be edited, opened or
     * voided. Any other status, or a claim whose due-by is inside a closed period, is refused (409).
     */
    @Transactional
    public Claim delete(String sheetId, String user, long claimId) {
        Claim claim = claims.lockByIdAndSheetId(claimId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        refuseIfClosed(sheetId, claim.getDueBy());
        if (!claim.getStatus().canBecome(ClaimStatus.DELETED)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a " + claim.getStatus() + " claim cannot be deleted; only a DRAFT can");
        }
        refuseIfLockedByOther(sheetId, user, claim);
        Person person = personOf(sheetId, claim);
        Rollup.Snapshot before = rollup.snapshot(sheetId);
        claim.setStatus(ClaimStatus.DELETED);
        claim.unlock();
        Claim deleted = claims.saveAndFlush(claim);
        logStatus(user, person, deleted);
        record("CLAIM_DELETED", user, person, deleted);
        rollup.recordChanges(sheetId, user, before);
        return deleted;
    }

    /**
     * Restores a DELETED claim to DRAFT, on the same sheet-today it was deleted. A claim that is
     * not DELETED, one deleted on an earlier sheet-today, or one whose due-by is inside a closed
     * period is refused (409).
     */
    @Transactional
    public Claim restore(String sheetId, String user, long claimId) {
        Claim claim = claims.lockByIdAndSheetId(claimId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        refuseIfClosed(sheetId, claim.getDueBy());
        if (claim.getStatus() != ClaimStatus.DELETED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a " + claim.getStatus() + " claim cannot be restored; only a DELETED one can");
        }
        LocalDate today = sheets.today(sheetId);
        LocalDate deletedOn = null;
        for (ClaimLogEntry e : log.findByClaimIdOrderByIdAsc(claim.getId())) {
            if (e.getStatus() == ClaimStatus.DELETED) {
                deletedOn = e.getOn();
            }
        }
        if (deletedOn == null || !deletedOn.equals(today)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a claim can be restored only on the sheet-today it was deleted");
        }
        Person person = personOf(sheetId, claim);
        Rollup.Snapshot before = rollup.snapshot(sheetId);
        if (claim.correctsAnother()) {
            List<Claim> all = claims.findBySheetIdOrderByIdDesc(sheetId);
            Claim target = all.stream()
                    .filter(c -> c.getPersonId().equals(claim.getPersonId()) && claim.getCorrects().equals(c.getNumber())
                            && c.getStatus() == ClaimStatus.SETTLED)
                    .findFirst().orElse(null);
            if (target != null) {
                refuseIfOverRemaining(all, target, claim.getId(), claim.getAmount());
            }
        }
        claim.setStatus(ClaimStatus.DRAFT);
        Claim restored = claims.saveAndFlush(claim);
        logStatus(user, person, restored);
        record("CLAIM_RESTORED", user, person, restored);
        rollup.recordChanges(sheetId, user, before);
        return restored;
    }

    /**
     * Raises the claim's proofs count by one, a proof of the kind (receipt or photo; null when none
     * was chosen, then a receipt, and the audit line carries no kind). A SETTLED, VOID or DELETED claim, or one dated inside a closed
     * period, is refused (409).
     */
    @Transactional
    public Claim addProof(String sheetId, String user, long claimId, String kind) {
        Claim claim = claims.lockByIdAndSheetId(claimId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        refuseIfClosed(sheetId, claim.getDueBy());
        if (claim.getStatus() == ClaimStatus.SETTLED || claim.getStatus() == ClaimStatus.VOID
                || claim.getStatus() == ClaimStatus.DELETED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a " + claim.getStatus() + " claim cannot take a proof");
        }
        Person person = personOf(sheetId, claim);
        claim.addProof(kind);
        Claim proven = claims.saveAndFlush(claim);
        record("CLAIM_PROOF_ADDED", user, person, proven, proven.getNumber(), " proofs=" + proven.getProofs()
                + (kind == null ? "" : " kind=" + kind));
        return proven;
    }

    /**
     * Refuses (422) opening a claim with an empty note whose due is above the note threshold in
     * force on its date (none: no threshold; a due of n/a is within it).
     */
    private void refuseIfUnnoted(String sheetId, Claim claim, BigDecimal due) {
        if (due == null || (claim.getNote() != null && !claim.getNote().isBlank())) {
            return;
        }
        BigDecimal threshold = settings.noteThresholdOn(sheetId, claim.getDate());
        if (threshold != null && due.compareTo(threshold) > 0) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "a claim whose due is above " + threshold.toPlainString() + " needs a note to be opened");
        }
    }

    /**
     * Refuses (422) settling or approving a claim whose due is above the proof threshold in force
     * on its date — its person's grade's (the grade on the claim's date) when one is set then, else
     * the sheet's (none: no threshold; a due of n/a is within it) — while it has no proofs, or, while
     * the sheet's proof kinds are set, no proof of one of those kinds.
     */
    private void refuseIfUnproven(String sheetId, Person person, Claim claim, BigDecimal due) {
        if (due == null) {
            return;
        }
        List<String> kinds = settings.proofKinds(sheetId);
        boolean proven = claim.getProofs() > 0 && kinds.stream().allMatch(k -> claim.proofsOfKind(k) > 0);
        if (proven) {
            return;
        }
        BigDecimal threshold = settings.proofThresholdFor(sheetId,
                person == null ? null : person.gradeOn(claim.getDate()), claim.getDate());
        if (threshold != null && due.compareTo(threshold) > 0) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "a claim whose due is above " + threshold.toPlainString() + " needs a proof first");
        }
    }

    /**
     * Refuses voiding a SETTLED claim unless the user is a steward (403) and the sheet's today is
     * within 7 days of its settlement, the date its status log first shows it SETTLED (409).
     */
    private void refuseUnlessVoidableSettled(String sheetId, String user, Claim claim) {
        access.refuseUnlessSteward(sheetId, user, "void a settled claim");
        LocalDate settled = log.findByClaimIdOrderByIdAsc(claim.getId()).stream()
                .filter(e -> e.getStatus() == ClaimStatus.SETTLED)
                .map(ClaimLogEntry::getOn)
                .findFirst().orElse(null);
        LocalDate today = sheets.today(sheetId);
        if (settled == null || today.isBefore(settled) || today.isAfter(settled.plusDays(7))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a settled claim can only be voided within 7 days of its settlement");
        }
    }

    /** The claim, locked, when it is PENDING and dated outside any closed period; else refused (404/409). */
    private Claim pending(String sheetId, long claimId) {
        Claim claim = claims.lockByIdAndSheetId(claimId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        refuseIfClosed(sheetId, claim.getDueBy());
        if (claim.getStatus() != ClaimStatus.PENDING) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a " + claim.getStatus() + " claim is not pending");
        }
        return claim;
    }

    /** Refuses (403) a user who is neither a steward of the sheet nor the approver of the claim's person. */
    private void refuseUnlessStewardOrApprover(String sheetId, String user, Claim claim, String what) {
        Person person = personOf(sheetId, claim);
        if (user.equals(person.getApprover())) {
            return;
        }
        access.refuseUnlessSteward(sheetId, user, what);
    }

    private Person personOf(String sheetId, Claim claim) {
        return people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
    }

    /** The settled due as its audit field: due=<due>, n/a when none was fixed. */
    private static String dueField(Claim claim) {
        return " due=" + (claim.getSettledDue() == null ? "n/a" : claim.getSettledDue().toPlainString());
    }

    /**
     * Gives a settling claim its number, with the sheet locked so two claims opened at once never
     * share one: while period numbering is on (a date, and the sheet's today on or after it) the
     * next in its period's series (&lt;period&gt;-&lt;n&gt;), or in the X series when its due-by is in no
     * period; otherwise the next in the fiscal year series FY&lt;yyyy&gt;-&lt;n&gt; of its due-by (by the
     * sheet's fiscal start month), counting from 1 within the fiscal year, the series shared by
     * every sheet of the tree (all of them locked while the number is taken).
     */
    private void number(String sheetId, Claim claim) {
        Sheet sheet = sheets.lock(sheetId);
        if (sheet.numbersByPeriod()) {
            String series = seriesOf(sheetId, claim.getDueBy());
            long last = Math.max(claims.lastInSeries(sheetId, series), retired.lastInSeries(sheetId, series));
            claim.setNumber(series, last + 1);
        } else {
            LocalDate placed = claim.getDueBy() != null ? claim.getDueBy() : claim.getDate();
            String series = "FY" + SheetSettings.fiscalYearOf(placed, settings.fiscalStartMonth(sheetId));
            long last = 0;
            for (String each : sheets.lockTree(sheetId)) {
                last = Math.max(last, Math.max(claims.lastInSeries(each, series), retired.lastInSeries(each, series)));
            }
            claim.setNumber(series, last + 1);
        }
    }

    /** Gives a claim being settled its number, unless it has one already. */
    private void numberIfNone(String sheetId, Claim claim) {
        if (claim.getNumber() == null) {
            number(sheetId, claim);
        }
    }

    /** Gives a claim arriving on the sheet the sheet's next number, as opening it there would. */
    @Transactional
    public void numberArrived(String sheetId, Claim claim) {
        number(sheetId, claim);
    }

    /** Retires the number a claim leaving the sheet had there, so the sheet never gives it again. */
    @Transactional
    public void retireLeaving(String sheetId, Claim claim) {
        if (claim.getNumberSeries() != null && claim.getNumberSeq() != null) {
            retired.saveAndFlush(new RetiredNumber(sheetId, claim.getNumberSeries(), claim.getNumberSeq()));
        }
    }

    /**
     * Gives a moved claim the next number in the sequence it would now be numbered in; the number it
     * gave up is retired, never given again. A draft has no number and gets none.
     */
    private void renumber(String sheetId, Claim claim) {
        if (claim.getNumber() == null) {
            return;
        }
        if (claim.getNumberSeries() != null) {
            retired.saveAndFlush(new RetiredNumber(sheetId, claim.getNumberSeries(), claim.getNumberSeq()));
        }
        number(sheetId, claim);
    }

    /** The numbering series of a due-by: the name of the period containing it, else X. */
    private String seriesOf(String sheetId, LocalDate date) {
        return periods.findBySheetIdOrderByFromAsc(sheetId).stream()
                .filter(p -> p.contains(date))
                .map(Period::getName)
                .findFirst().orElse("X");
    }

    /**
     * Refuses (409) opening a claim whose period (the one containing its due-by) caps each person's
     * claims in it, when the person already has that many OPEN or PENDING claims in it. Called with
     * the sheet locked, so two claims opened at once are counted one after the other.
     */
    private void refuseIfOverCap(String sheetId, Claim claim) {
        Period period = periods.findBySheetIdOrderByFromAsc(sheetId).stream()
                .filter(p -> p.contains(claim.getDueBy()))
                .findFirst().orElse(null);
        if (period == null || period.getCap() == null) {
            return;
        }
        long held = claims.findBySheetIdAndPersonIdOrderByIdAsc(sheetId, claim.getPersonId()).stream()
                .filter(c -> !c.getId().equals(claim.getId()))
                .filter(c -> c.getStatus().isOpen() && period.contains(c.getDueBy()))
                .count();
        if (held >= period.getCap()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the person already has " + held
                    + " open or pending claims in period " + period.getName() + ", its cap");
        }
    }

    /**
     * Refuses (409) opening a claim when the sheet has a maximum of open claims per person and the
     * person already has that many OPEN or PENDING claims. Called with the sheet locked, so two
     * claims opened at once are counted one after the other.
     */
    private void refuseIfOverMaxOpen(String sheetId, Claim claim) {
        Integer max = settings.maxOpen(sheetId);
        if (max == null) {
            return;
        }
        long held = claims.findBySheetIdAndPersonIdOrderByIdAsc(sheetId, claim.getPersonId()).stream()
                .filter(c -> !c.getId().equals(claim.getId()))
                .filter(c -> c.getStatus().isOpen())
                .count();
        if (held >= max) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the person already has " + held
                    + " open or pending claims, the sheet's maximum");
        }
    }

    /** Refuses (422) a claim dated after the person's retirement date. */
    private static void refuseIfRetired(Person person, LocalDate date) {
        if (person.isRetiredOn(date)) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "the claim is dated after the person's retirement on " + person.retirementBefore(date));
        }
    }

    /**
     * Refuses (409) a change to a claim whose period is closed: a claim belongs to the period
     * containing its due-by (as fixed at creation; for a claim about to be added, the due-by it
     * would be fixed with). The sheet is locked first so the check cannot race a period being closed.
     */
    private void refuseIfClosed(String sheetId, LocalDate date) {
        sheets.lock(sheetId);
        if (periods.closedOn(sheetId, date)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the claim's due-by is in a closed period");
        }
    }

    /** One NOTIFY line per user watching the person, in the order they started watching. */
    private void notifyWatchers(String user, Person person, Claim claim) {
        for (PersonWatch watch : watches.findByPersonIdOrderByIdAsc(person.getId())) {
            audit.recordOnCommit("NOTIFY sheet=" + claim.getSheetId() + " by=" + user
                    + " user=" + watch.getUserName() + " person=" + person.getName()
                    + " number=" + claim.getNumber());
        }
    }

    /** The amount as the screen shows it (two decimals), the date as yyyy-mm-dd, and the number if any. */
    private void record(String event, String user, Person person, Claim claim) {
        record(event, user, person, claim, claim.getNumber(), "");
    }

    /**
     * As above, with number=<number> when the claim has (or had) a number, then {@code extra}
     * (any further fields, each with its leading space).
     */
    private void record(String event, String user, Person person, Claim claim, String number, String extra) {
        audit.recordOnCommit(event + " sheet=" + claim.getSheetId() + " by=" + user
                + " person=" + person.getName()
                + " amount=" + claim.getAmount().setScale(2, RoundingMode.UNNECESSARY).toPlainString()
                + " date=" + claim.getDate()
                + (number == null ? "" : " number=" + number)
                + extra);
    }

    /** The amount, already checked to be a number with up to two decimals, kept with two. */
    private static BigDecimal amountOf(ClaimRequest request) {
        return new BigDecimal(request.amount().strip()).setScale(2, RoundingMode.UNNECESSARY);
    }

    /**
     * The date given, or when blank the sheet's entry date while one is set, else its today;
     * anything else is refused (400).
     */
    private LocalDate dateOf(String sheetId, ClaimRequest request) {
        String date = request.date() == null ? "" : request.date().strip();
        if (date.isEmpty()) {
            return sheets.load(sheetId).defaultClaimDate();
        }
        try {
            return LocalDate.parse(date);
        } catch (DateTimeParseException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "not a date: " + date);
        }
    }

    /**
     * For a correction (a negative amount): the number it corrects, which must name a SETTLED claim
     * of the same person; otherwise the correction is refused (400). Any other claim corrects nothing.
     */
    private String correctsOf(String sheetId, long personId, Long claimId, BigDecimal amount,
            ClaimRequest request) {
        if (amount.signum() >= 0) {
            return null;
        }
        String number = request.corrects() == null ? "" : request.corrects().strip();
        if (number.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "a negative amount is a correction: name the number of the settled claim it corrects");
        }
        List<Claim> all = claims.findBySheetIdOrderByIdDesc(sheetId);
        Claim target = all.stream()
                .filter(c -> c.getPersonId() == personId && number.equals(c.getNumber())
                        && c.getStatus() == ClaimStatus.SETTLED)
                .findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "a correction must name a settled claim of the same person"));
        refuseIfOverRemaining(all, target, claimId, amount);
        return number;
    }

    /**
     * A correction may not exceed what remains of the claim it corrects: the target's amount less
     * the amounts of the corrections already made against it (VOID or DELETED ones, and the claim
     * itself when it is being edited or restored, left out). A larger correction is refused (400).
     */
    private static void refuseIfOverRemaining(List<Claim> all, Claim target, Long claimId, BigDecimal amount) {
        BigDecimal remaining = target.getAmount();
        for (Claim c : all) {
            if (c.getPersonId().equals(target.getPersonId()) && target.getNumber().equals(c.getCorrects())
                    && c.getStatus() != ClaimStatus.VOID && c.getStatus() != ClaimStatus.DELETED
                    && (claimId == null || c.getId() != claimId.longValue())) {
                remaining = remaining.add(c.getAmount());
            }
        }
        if (amount.negate().compareTo(remaining) > 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "a correction may not exceed what remains of the claim it corrects ("
                            + remaining.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString() + ")");
        }
    }

    /**
     * The tags given, comma separated: each trimmed and lower-cased, blanks and repeats dropped, sorted.
     */
    private static List<String> tagsOf(ClaimRequest request) {
        if (request.tags() == null) {
            return List.of();
        }
        return java.util.Arrays.stream(request.tags().split(","))
                .map(t -> t.strip().toLowerCase(java.util.Locale.ROOT))
                .filter(t -> !t.isEmpty())
                .distinct().sorted().toList();
    }

    /** Keeps each of the claim's tags among the tags ever used on the sheet. */
    /** Keeps the claim's tags among the tags ever used on the sheet. */
    public void keepTags(String sheetId, Claim claim) {
        for (String tag : claim.getTags()) {
            if (!tags.existsBySheetIdAndTag(sheetId, tag)) {
                tags.saveAndFlush(new SheetTag(sheetId, tag));
            }
        }
    }

    /** Every tag ever used on the sheet's claims, sorted. */
    @Transactional(readOnly = true)
    public List<String> tagsEverUsed(String sheetId) {
        return tags.findBySheetIdOrderByTagAsc(sheetId).stream().map(SheetTag::getTag).toList();
    }

    /**
     * The external reference given, surrounding spaces removed; null when blank. One already used by
     * another claim on the sheet, compared without regard to case, is refused (409).
     */
    private String refOf(String sheetId, Long claimId, ClaimRequest request) {
        String ref = request.ref() == null ? "" : request.ref().strip();
        if (ref.isEmpty()) {
            return null;
        }
        if (claims.refTaken(sheetId, ref, claimId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "reference " + ref + " is already used on the sheet");
        }
        return ref;
    }

    private static String noteOf(ClaimRequest request) {
        return request.note() == null ? "" : request.note().strip();
    }
}
