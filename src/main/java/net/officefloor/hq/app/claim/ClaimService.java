package net.officefloor.hq.app.claim;

import net.officefloor.hq.app.access.ViewerGuard;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.access.AccessService;
import net.officefloor.hq.app.access.Action;
import net.officefloor.hq.app.access.ActionRefusedException;
import net.officefloor.hq.app.access.Role;
import net.officefloor.hq.app.history.SheetAsOf;
import net.officefloor.hq.app.holiday.HolidayService;
import net.officefloor.hq.app.period.PeriodService;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonNotFoundException;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.person.PersonWatchRepository;
import net.officefloor.hq.app.person.PersonWatch;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ClaimService {

    private final ClaimRepository claims;
    private final PersonRepository people;
    private final RollupService rollup;
    private final SheetService sheets;
    private final PeriodService periods;
    private final Audit audit;
    private final AccessService access;
    private final ClaimLogRepository log;
    private final PersonWatchRepository watches;

    private final ViewerGuard viewers;
    private final HolidayService holidays;
    private final SheetTagRepository tags;
    private final VoidReasonRepository voidReasons;
    private final ClaimCommentRepository comments;
    private final ClaimLineRepository lines;
    private final SheetAsOf sheetAsOf;
    private final ClaimShareRepository shares;

    public ClaimService(ClaimRepository claims, PersonRepository people, RollupService rollup,
            SheetService sheets, PeriodService periods, Audit audit, AccessService access,
            ClaimLogRepository log, ViewerGuard viewers, PersonWatchRepository watches,
            HolidayService holidays, SheetTagRepository tags,
            VoidReasonRepository voidReasons, ClaimCommentRepository comments,
            ClaimLineRepository lines, SheetAsOf sheetAsOf, ClaimShareRepository shares) {
        this.shares = shares;
        this.sheetAsOf = sheetAsOf;
        this.lines = lines;
        this.comments = comments;
        this.voidReasons = voidReasons;
        this.tags = tags;
        this.holidays = holidays;
        this.watches = watches;
        this.viewers = viewers;
        this.log = log;
        this.access = access;
        this.periods = periods;
        this.claims = claims;
        this.people = people;
        this.rollup = rollup;
        this.sheets = sheets;
        this.audit = audit;
    }

    /** The sheet's today. */
    @Transactional(readOnly = true)
    public LocalDate today(String sheetId) {
        return sheets.today(sheetId);
    }

    /** The grace days of each of the claims, by claim id: those in force on its date for its person's
     *  grade in force on that date; a claim not here has none. */
    @Transactional(readOnly = true)
    public java.util.Map<Long, Integer> graces(String sheetId, List<Claim> of) {
        java.util.Map<Long, Person> byId = new java.util.HashMap<>();
        for (Person p : people.findBySheetIdOrderByListPositionAscIdAsc(sheetId)) {
            byId.put(p.getId(), p);
        }
        java.util.Map<Long, Integer> graces = new java.util.HashMap<>();
        for (Claim c : of) {
            Integer grace = rollup.grace(sheetId, byId.get(c.getPersonId()), c);
            if (grace != null) {
                graces.put(c.getId(), grace);
            }
        }
        return graces;
    }

    /** The sheet's claims, newest first. */
    @Transactional(readOnly = true)
    public List<Claim> list(String sheetId) {
        sheets.today(sheetId); // refuses a sheet never loaded
        return claims.findBySheetIdOrderByListOrderDescIdDesc(sheetId);
    }

    /** Add an ordinary claim (not a correction) for the person; a missing date takes the sheet's today. */
    @Transactional
    public Claim add(String sheetId, String user, Long personId, BigDecimal amount, LocalDate date,
            String note) {
        viewers.requireEditor(sheetId, user);
        return add(sheetId, user, personId, amount, date, note, null, null);
    }

    /** Add a claim for the person; a missing date takes the sheet's entry date while set, else its today. A negative amount is a
     *  correction and must name, by number, a SETTLED claim of the same person. */
    @Transactional
    public Claim add(String sheetId, String user, Long personId, BigDecimal amount, LocalDate date,
            String note, String corrects, String ref) {
        return add(sheetId, user, personId, amount, date, note, corrects, ref, null);
    }

    /** Add a claim (see above) carrying the tags given (comma separated; blank or null: none). */
    @Transactional
    public Claim add(String sheetId, String user, Long personId, BigDecimal amount, LocalDate date,
            String note, String corrects, String ref, String tagText) {
        viewers.requireEditor(sheetId, user);
        requireRefFree(sheetId, ref, null);
        LocalDate defaultDate = sheets.claimDefaultDate(sheetId);
        Person person = people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, personId));
        requireAddable(sheetId, person, amount, date, corrects);
        LocalDate on = date == null ? defaultDate : date;
        LocalDate dueBy = dueByFor(sheetId, person, on);
        RollupService.Snapshot before = rollup.capture(sheetId);
        Claim fresh = new Claim(sheetId, personId, amount, on, note, corrects, claims.nextListOrder(), dueBy);
        fresh.setTerms(termsFor(sheetId, person));
        // a late entry: the claim's period (by the due-by it is fixed with) is soft-closed
        boolean late = periods.inSoftClosed(sheetId, dueBy);
        if (late) {
            fresh.markLateEntry();
        }
        fresh.setRef(ref);
        fresh.setTags(tagText);
        Claim claim = claims.saveAndFlush(fresh);
        noteTags(sheetId, claim);
        List<String> extra = new ArrayList<>();
        if (claim.getRef() != null) {
            extra.add("ref=" + claim.getRef());
        }
        if (!claim.getTags().isEmpty()) {
            extra.add("tags=" + String.join(",", claim.getTags()));
        }
        auditClaim("CLAIM_ADDED", user, person, claim, claim.getNumber(), extra.toArray(String[]::new));
        if (late) {
            auditClaim("LATE_ENTRY", user, person, claim);
        }
        logStatus(user, person, claim);
        rollup.record(sheetId, user, before);
        return claim;
    }

    /** Checks, writing nothing, that a claim could be added for the person by the claim form's rules:
     *  its date (or the sheet's today) in no closed period and not after the person's retirement, and
     *  a negative amount only as a correction of a settled claim. Refused (thrown) otherwise. */
    @Transactional(readOnly = true)
    public void requireAddable(String sheetId, Person person, BigDecimal amount, LocalDate date,
            String corrects) {
        LocalDate on = date == null ? sheets.claimDefaultDate(sheetId) : date;
        // the claim's period is the one its due-by (as it would be fixed now) falls in
        periods.requireOpen(sheetId, dueByFor(sheetId, person, on));
        person.requireClaimable(on);
        requireValidCorrection(sheetId, person.getId(), amount, corrects, null);
    }

    /** Refused when another claim on the sheet than `self` (null: none) already carries the reference,
     *  compared without regard to case. A blank reference is no reference and is never refused. */
    @Transactional(readOnly = true)
    public void requireRefFree(String sheetId, String ref, Long self) {
        String key = Claim.refKeyOf(ref);
        if (key == null) {
            return;
        }
        claims.findFirstBySheetIdAndRefKey(sheetId, key)
                .filter(c -> !c.getId().equals(self))
                .ifPresent(c -> {
                    throw new DuplicateRefException(Claim.refOf(ref));
                });
    }

    /** The due-by a claim dated `on` for the person, created now, is fixed with: the terms-th business
     *  day after its date (skipping Saturdays, Sundays and the sheet's holidays as they are now), by the
     *  terms in force on the day it is created (see {@link #termsFor}). */
    private LocalDate dueByFor(String sheetId, Person person, LocalDate on) {
        return holidays.businessDaysAfter(sheetId, on, termsFor(sheetId, person));
    }

    /** The terms a claim for the person created now is fixed with: those in force on the day it is
     *  created (the sheet's today), whatever the claim's date: the person's own on that day, else those
     *  of the grade they had that day, else the sheet's on that day. */
    private int termsFor(String sheetId, Person person) {
        LocalDate created = sheets.today(sheetId);
        Integer own = person.termsOn(created);
        return own != null ? own
                : access.termsFor(sheetId, person.gradeOn(created), created);
    }

    /** The sheet's claim of this id, if any. */
    @Transactional(readOnly = true)
    public java.util.Optional<Claim> find(String sheetId, Long id) {
        return claims.findByIdAndSheetId(id, sheetId);
    }

    /** Save a DRAFT claim's editor; a missing date takes the sheet's today. Refused for any other status.
     *  A null `ref` keeps the claim's reference; a blank one removes it. */
    @Transactional
    public Claim update(String sheetId, String user, Long id, BigDecimal amount, LocalDate date,
            String note, String corrects, String ref) {
        return update(sheetId, user, id, amount, date, note, corrects, ref, null);
    }

    /** Save a DRAFT claim's editor (see above); a null `tagText` keeps the claim's tags, a blank one removes them. */
    @Transactional
    public Claim update(String sheetId, String user, Long id, BigDecimal amount, LocalDate date,
            String note, String corrects, String ref, String tagText) {
        viewers.requireEditor(sheetId, user);
        LocalDate today = sheets.today(sheetId);
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ClaimNotFoundException(sheetId, id));
        if (claim.getStatus() != ClaimStatus.DRAFT) {
            // only a draft can be edited: to change an open claim, void it and add a new one
            throw new ClaimNotEditableException(id, claim.getStatus());
        }
        if (claim.isLockedFor(user.trim())) {
            throw new ClaimLockedException(id, claim.getLockedBy());
        }
        // the edit leaves its due-by, so its period, as it is
        periods.requireOpen(sheetId, claim.getPeriodDate());
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, claim.getPersonId()));
        person.requireClaimable(date == null ? today : date);
        requireValidCorrection(sheetId, claim.getPersonId(), amount, corrects, claim.getId());
        List<ClaimLine> its = lines.findBySheetIdAndClaimIdOrderByIdAsc(sheetId, id);
        if (!its.isEmpty() && amount.compareTo(linesTotal(its)) != 0) {
            // with lines, the amount is the lines added up: another amount typed is refused
            throw new ClaimAmountFromLinesException(id);
        }
        if (ref != null) {
            requireRefFree(sheetId, ref, claim.getId());
        }
        RollupService.Snapshot before = rollup.capture(sheetId);
        claim.update(amount, date == null ? today : date, note, corrects);
        if (ref != null) {
            claim.setRef(ref);
        }
        if (tagText != null) {
            claim.setTags(tagText);
            noteTags(sheetId, claim);
        }
        claim.setEditedBy(user.trim());
        claim.unlock();
        claims.flush();
        auditClaim("CLAIM_EDITED", user, person, claim);
        rollup.record(sheetId, user, before);
        return claim;
    }

    /** Open a claim's editor: the claim is locked for every other user until the editor is saved or
     *  cancelled, or the sheet's today changes. Refused (writing nothing, taking no lock) for a viewer,
     *  a claim that is not a DRAFT, one dated in a closed period, or one another user holds open. Any
     *  other editor the user holds open on the same person's claims is closed (the person has one form). */
    @Transactional
    public Claim lock(String sheetId, String user, Long id) {
        viewers.requireEditor(sheetId, user);
        String by = user.trim();
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ClaimNotFoundException(sheetId, id));
        if (claim.getStatus() != ClaimStatus.DRAFT) {
            throw new ClaimNotEditableException(id, claim.getStatus());
        }
        periods.requireOpen(sheetId, claim.getPeriodDate());
        if (claim.isLockedFor(by)) {
            throw new ClaimLockedException(id, claim.getLockedBy());
        }
        for (Claim other : claims.findBySheetIdAndPersonIdAndLockedBy(sheetId, claim.getPersonId(), by)) {
            other.unlock();
        }
        claim.lock(by);
        claims.flush();
        return claim;
    }

    /** Cancel a claim's editor: the user's lock on it is released. Nothing changes when they hold none. */
    @Transactional
    public Claim unlock(String sheetId, String user, Long id) {
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ClaimNotFoundException(sheetId, id));
        if (user.trim().equals(claim.getLockedBy())) {
            claim.unlock();
            claims.flush();
        }
        return claim;
    }

    /** Change a claim's status (open, settle or void); refused (writing nothing) when its current status
     *  does not allow it. A clerk's settle of a claim due above the clerk limit makes it PENDING instead. */
    @Transactional
    public Claim changeStatus(String sheetId, String user, Long id, ClaimStatus next) {
        return changeStatus(sheetId, user, id, next, null);
    }

    /** As {@link #changeStatus(String, String, Long, ClaimStatus)}, a void with the reason chosen from the
     *  sheet's list (null or blank: none): while the list is not empty a void needs one on it. */
    @Transactional
    public Claim changeStatus(String sheetId, String user, Long id, ClaimStatus next, String voidReason) {
        return changeStatus(sheetId, user, id, next, voidReason, null);
    }

    /** As {@link #changeStatus(String, String, Long, ClaimStatus, String)}, a settle made as part of the
     *  bulk-settle batch numbered `batch` (null: one at a time); a claim it settles (or makes PENDING)
     *  keeps the batch number, and the sheet records the batch. */
    @Transactional
    public Claim changeStatus(String sheetId, String user, Long id, ClaimStatus next, String voidReason,
            Integer batch) {
        return changeStatus(sheetId, user, id, next, voidReason, batch, false, null);
    }

    /** Settle an OPEN claim as of a date (null: as of the sheet's today). Given a date on or before the
     *  sheet's today, the frozen due is the claim's due as it stood at the end of that date (every change
     *  made while the sheet's today was on or before it, with that date as today, as the as-of view works
     *  it out) and CLAIM_SETTLED gains on=<date> at its end. Refused for a date after the sheet's today or
     *  a claim that did not exist then. */
    @Transactional
    public Claim settle(String sheetId, String user, Long id, LocalDate on) {
        return changeStatus(sheetId, user, id, ClaimStatus.SETTLED, null, null, false, on);
    }

    /** As {@link #changeStatus(String, String, Long, ClaimStatus, String, Integer)}; `judgedElsewhere`: a
     *  settle whose four-eyes and proof rules were already judged on the claim it was split off. */
    private Claim changeStatus(String sheetId, String user, Long id, ClaimStatus next, String voidReason,
            Integer batch, boolean judgedElsewhere, LocalDate on) {
        viewers.requireEditor(sheetId, user);
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ClaimNotFoundException(sheetId, id));
        Action action = switch (next) {
            case OPEN -> Action.open;
            case SETTLED -> Action.settle;
            case VOID -> Action.void_;
            case DRAFT, PENDING, DELETED, REVIEW -> null;
        };
        if (action != null && !access.may(sheetId, user.trim(), action)) {
            throw new ActionRefusedException("Your role may not " + action.key() + " a claim");
        }
        periods.requireOpen(sheetId, claim.getPeriodDate());
        RollupService.Snapshot before = rollup.capture(sheetId);
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, claim.getPersonId()));
        // its due while still OPEN: the bound figure (or else the live one) with its late charge
        BigDecimal dueNow = rollup.due(sheetId, person, claim);
        // open only a DRAFT, settle only an OPEN claim (a PENDING one is approved or rejected)
        boolean allowed = switch (next) {
            case OPEN -> claim.getStatus() == ClaimStatus.DRAFT;
            case SETTLED -> claim.getStatus() == ClaimStatus.OPEN;
            case VOID -> claim.getStatus().canBecome(ClaimStatus.VOID);
            case DRAFT, PENDING, DELETED, REVIEW -> false;
        };
        if (!allowed) {
            throw new ClaimStatusConflictException(id, claim.getStatus(), next);
        }
        if (next == ClaimStatus.SETTLED && on != null) {
            LocalDate today = sheets.today(sheetId);
            if (on.isAfter(today)) {
                throw new InvalidSettleDateException("A settle date is not after the sheet's today " + today);
            }
            // worked out before this transaction writes anything (the sheet as of the date is rebuilt in a
            // transaction of its own, then thrown away)
            synchronized (SheetAsOf.lockFor(sheetId)) {
                dueNow = sheetAsOf.atEndOf(sheetId, on, then -> {
                    if (!then.hadClaim(id)) {
                        throw new InvalidSettleDateException("The claim did not exist on " + on);
                    }
                    Claim claimThen = claims.findByIdAndSheetId(id, sheetId)
                            .orElseThrow(() -> new InvalidSettleDateException("The claim did not exist on " + on));
                    Person personThen = people.findByIdAndSheetId(claimThen.getPersonId(), sheetId)
                            .orElseThrow(() -> new InvalidSettleDateException("The claim did not exist on " + on));
                    return rollup.due(sheetId, personThen, claimThen);
                });
            }
        }
        if (next == ClaimStatus.OPEN && person.isFlaggedOn(sheets.today(sheetId))
                && access.roleOf(sheetId, user.trim()) != Role.steward) {
            // a person flagged on the sheet's today: only a steward may open their claims
            throw new FlaggedPersonException(person.getName(), person.flagOn(sheets.today(sheetId)));
        }
        if (next == ClaimStatus.OPEN) {
            // its period may cap how many OPEN or PENDING claims its person has in it
            periods.requireUnderCap(sheetId, claim);
            // the sheet may cap how many OPEN or PENDING claims a person has at all
            requireUnderMaxOpen(sheetId, claim);
        }
        // a SETTLED claim is voided only by a steward, within 7 days of its settlement
        BigDecimal reversed = null;
        boolean voidsSettled = next == ClaimStatus.VOID && claim.getStatus() == ClaimStatus.SETTLED;
        if (voidsSettled) {
            requireSettledVoidable(sheetId, user.trim(), claim);
            reversed = claim.getSettledDue();
        }
        String reason = voidReason == null || voidReason.isBlank() ? null : voidReason.trim();
        if (next == ClaimStatus.VOID) {
            boolean listed = reason == null ? !voidReasons.existsBySheetId(sheetId)
                    : voidReasons.existsBySheetIdAndReason(sheetId, reason);
            if (!listed) {
                throw new VoidReasonRequiredException(id);
            }
        }
        if (next == ClaimStatus.SETTLED && claim.isDeferredOn(sheets.today(sheetId))) {
            // a deferred claim cannot be settled until the sheet's today reaches its date
            throw new ClaimDeferredException(id, claim.getDeferredUntil());
        }
        String by = user.trim();
        if (next == ClaimStatus.SETTLED && !judgedElsewhere && claim.isOpenedOrEditedBy(by)) {
            throw new SelfSettleException(id, by);
        }
        if (next == ClaimStatus.OPEN && (claim.getNote() == null || claim.getNote().isBlank())
                && access.needsNote(sheetId, claim.getDate(), dueNow)) {
            // due above the note threshold in force on its date: it needs a note to open
            throw new NoteRequiredException(id);
        }
        if (next == ClaimStatus.SETTLED && !judgedElsewhere) {
            // before the clerk limit: without a proof it never goes to PENDING
            requireProof(sheetId, person, claim, dueNow);
        }
        ClaimStatus to = next;
        if (next == ClaimStatus.SETTLED && !access.maySettle(sheetId, by,
                person.gradeOn(sheets.today(sheetId)), claim.getDate(), dueNow)) {
            // above the clerk limit: it waits for a steward's approval
            to = ClaimStatus.PENDING;
        }
        if (next == ClaimStatus.OPEN && access.needsReview(sheetId, claim.getDate(), dueNow)) {
            // due above the review threshold in force on its date: it waits for a steward's review
            to = ClaimStatus.REVIEW;
        }
        claim.changeStatus(to);
        if (to == ClaimStatus.VOID) {
            claim.setVoidReason(reason);
        }
        String number = claim.getNumber();
        if (to == ClaimStatus.OPEN) {
            // no number until it is settled
            claim.setOpenedBy(by);
        }
        if (to == ClaimStatus.REVIEW) {
            // no number until it is settled; who opened it, and on what day, is recorded now
            claim.setOpenedBy(by);
            claim.setReviewDay(sheets.today(sheetId));
        }
        if (to == ClaimStatus.PENDING) {
            // the day it went to PENDING, for the sheet's pending SLA
            claim.setPendingDay(sheets.today(sheetId));
        }
        if (to == ClaimStatus.SETTLED) {
            // settling freezes the due it had, late charge and all
            claim.setSettledDue(dueNow);
            number = numberOnSettle(sheetId, claim);
        }
        if (next == ClaimStatus.SETTLED) {
            claim.setSettleBatch(batch);
            if (batch != null) {
                sheets.recordSettleBatch(sheetId, batch);
            }
        }
        claims.flush();
        String event = switch (to) {
            case OPEN -> "CLAIM_OPENED";
            case PENDING -> "CLAIM_PENDING";
            case SETTLED -> "CLAIM_SETTLED";
            case VOID -> "CLAIM_VOIDED";
            case REVIEW -> "CLAIM_REVIEW";
            case DRAFT, DELETED -> throw new IllegalStateException();
        };
        logStatus(user, person, claim);
        if (to == ClaimStatus.SETTLED) {
            if (on == null) {
                auditClaim(event, user, person, claim, number, "due=" + text(claim.getSettledDue()));
            } else {
                auditClaim(event, user, person, claim, number, "due=" + text(claim.getSettledDue()), "on=" + on);
            }
            notifyWatchers(user, person, number);
        } else if (voidsSettled) {
            // the settled due it reverses; n/a when it was settled with none
            auditClaim(event, user, person, claim, number, reasoned(reason, "reversed=" + text(reversed)));
        } else if (to == ClaimStatus.VOID) {
            auditClaim(event, user, person, claim, number, reasoned(reason));
        } else {
            auditClaim(event, user, person, claim, number);
        }
        rollup.record(sheetId, user, before);
        return claim;
    }

    /** Delete a DRAFT claim: it becomes DELETED, counting nowhere, its log gains a DELETED line and
     *  CLAIM_DELETED is written. Refused (writing nothing) for any other status or a claim in a closed period. */
    @Transactional
    public Claim delete(String sheetId, String user, Long id) {
        viewers.requireEditor(sheetId, user);
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ClaimNotFoundException(sheetId, id));
        if (claim.getStatus() != ClaimStatus.DRAFT) {
            throw new ClaimStatusConflictException(id, claim.getStatus(), ClaimStatus.DELETED);
        }
        periods.requireOpen(sheetId, claim.getPeriodDate());
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, claim.getPersonId()));
        claim.changeStatus(ClaimStatus.DELETED);
        claims.flush();
        logStatus(user, person, claim);
        auditClaim("CLAIM_DELETED", user, person, claim);
        return claim;
    }

    /** Restore a DELETED claim to DRAFT: its log gains a DRAFT line and CLAIM_RESTORED is written. Refused
     *  (writing nothing) for any other status, or on a sheet-today other than the one it was deleted on. */
    @Transactional
    public Claim restore(String sheetId, String user, Long id) {
        viewers.requireEditor(sheetId, user);
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ClaimNotFoundException(sheetId, id));
        if (claim.getStatus() != ClaimStatus.DELETED) {
            throw new ClaimStatusConflictException(id, claim.getStatus(), ClaimStatus.DRAFT);
        }
        LocalDate deletedOn = log.findBySheetIdAndClaimIdOrderByIdAsc(sheetId, id).stream()
                .filter(e -> e.getStatus() == ClaimStatus.DELETED)
                .map(ClaimLogEntry::getOn)
                .reduce((a, b) -> b)
                .orElse(null);
        if (deletedOn == null || !deletedOn.equals(sheets.today(sheetId))) {
            throw new ClaimStatusConflictException(id, claim.getStatus(), ClaimStatus.DRAFT);
        }
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, claim.getPersonId()));
        if (claim.getCorrects() != null) {
            // a restored correction still may not exceed what remains of the claim it corrects
            List<Claim> theirs = claims.findBySheetIdAndPersonIdOrderByIdDesc(sheetId, claim.getPersonId());
            theirs.stream()
                    .filter(c -> claim.getCorrects().equals(c.getNumber()) && c.getStatus() == ClaimStatus.SETTLED)
                    .findFirst()
                    .filter(t -> claim.getAmount().negate().compareTo(remainingOf(t, theirs, claim.getId())) > 0)
                    .ifPresent(t -> {
                        throw new InvalidCorrectionException("A correction of " + claim.getAmount().negate().toPlainString()
                                + " exceeds what remains of claim " + t.getNumber());
                    });
        }
        claim.changeStatus(ClaimStatus.DRAFT);
        claims.flush();
        logStatus(user, person, claim);
        auditClaim("CLAIM_RESTORED", user, person, claim);
        return claim;
    }

    /** The fields given, then reason=<reason> at the end when a void reason was given. */
    private static String[] reasoned(String reason, String... fields) {
        List<String> all = new ArrayList<>(List.of(fields));
        if (reason != null) {
            all.add("reason=" + reason);
        }
        return all.toArray(String[]::new);
    }

    /** The days after its settlement within which a steward may still void a SETTLED claim. */
    private static final int VOID_SETTLED_DAYS = 7;

    /** Refused unless the user is a steward and the sheet's today is no more than 7 days after the
     *  claim's settlement (its status log's last SETTLED date). */
    private void requireSettledVoidable(String sheetId, String by, Claim claim) {
        if (access.roleOf(sheetId, by) != Role.steward) {
            throw new ActionRefusedException("Only a steward may void a settled claim");
        }
        LocalDate settledOn = log.findBySheetIdAndClaimIdOrderByIdAsc(sheetId, claim.getId()).stream()
                .filter(e -> e.getStatus() == ClaimStatus.SETTLED)
                .map(ClaimLogEntry::getOn)
                .reduce((a, b) -> b)
                .orElse(null);
        LocalDate today = sheets.today(sheetId);
        if (settledOn == null || today.isAfter(settledOn.plusDays(VOID_SETTLED_DAYS))) {
            throw new ClaimStatusConflictException(claim.getId(), claim.getStatus(), ClaimStatus.VOID);
        }
    }

    /** Refused when the claim's due is above the proof threshold in force on its date (its person's grade's
     *  then when set, else the sheet's) and it has no proof. */
    private void requireProof(String sheetId, Person person, Claim claim, BigDecimal due) {
        if (!access.needsProof(sheetId, person.gradeOn(claim.getDate()), claim.getDate(), due)) {
            return;
        }
        if (claim.getProofs() == 0) {
            throw new ProofRequiredException(claim.getId());
        }
        // while the sheet lists proof kinds, at least one proof of each listed kind
        for (ProofKind kind : access.proofKindList(sheetId)) {
            if (claim.getProofs(kind) == 0) {
                throw new ProofRequiredException(claim.getId(), kind);
            }
        }
    }

    /** Raise a claim's proofs count by one, a proof of the kind given (null: none chosen, a receipt). Refused (writing nothing) for a SETTLED or VOID claim, or a
     *  claim dated in a closed period. */
    @Transactional
    public Claim addProof(String sheetId, String user, Long id, ProofKind kind) {
        viewers.requireEditor(sheetId, user);
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ClaimNotFoundException(sheetId, id));
        if (claim.getStatus() == ClaimStatus.SETTLED || claim.getStatus() == ClaimStatus.VOID
                || claim.getStatus() == ClaimStatus.DELETED) {
            throw new ProofRefusedException(id, claim.getStatus());
        }
        periods.requireOpen(sheetId, claim.getPeriodDate());
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, claim.getPersonId()));
        claim.addProof(kind == null ? ProofKind.RECEIPT : kind);
        claims.flush();
        if (kind == null) {
            auditClaim("CLAIM_PROOF_ADDED", user, person, claim, claim.getNumber(), "proofs=" + claim.getProofs());
        } else {
            auditClaim("CLAIM_PROOF_ADDED", user, person, claim, claim.getNumber(), "proofs=" + claim.getProofs(),
                    "kind=" + kind.key());
        }
        return claim;
    }

    /** Remind an OPEN or PENDING claim: REMIND is written and the claim shows the sheet's today as its
     *  reminded date. Refused (writing nothing) for a claim in any other status or one already reminded
     *  on the sheet's today. */
    @Transactional
    public Claim remind(String sheetId, String user, Long id) {
        viewers.requireEditor(sheetId, user);
        LocalDate today = sheets.today(sheetId);
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ClaimNotFoundException(sheetId, id));
        if (claim.getStatus() != ClaimStatus.OPEN && claim.getStatus() != ClaimStatus.PENDING) {
            throw new InvalidReminderException("Only an OPEN or PENDING claim can be reminded; claim " + id
                    + " is " + claim.getStatus());
        }
        if (today.equals(claim.getReminded())) {
            throw new InvalidReminderException("Claim " + id + " was already reminded on " + today);
        }
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, claim.getPersonId()));
        boolean escalates = claim.escalatesOn(today, access.escalateAfter(sheetId));
        claim.remind(today);
        if (escalates) {
            claim.escalate();
        }
        claims.flush();
        auditClaim("REMIND", user, person, claim);
        if (escalates) {
            auditClaim("ESCALATE", user, person, claim);
        }
        return claim;
    }

    /** Defer an OPEN claim until a date after the sheet's today. Refused (writing nothing) for a claim
     *  that is not OPEN, a date not after today, or a claim dated in a closed period. */
    @Transactional
    public Claim defer(String sheetId, String user, Long id, LocalDate until) {
        viewers.requireEditor(sheetId, user);
        LocalDate today = sheets.today(sheetId);
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ClaimNotFoundException(sheetId, id));
        if (claim.getStatus() != ClaimStatus.OPEN) {
            throw new InvalidDeferralException("Only an OPEN claim can be deferred; claim " + id + " is "
                    + claim.getStatus());
        }
        if (until == null || !until.isAfter(today)) {
            throw new InvalidDeferralException("A claim is deferred only to a date after the sheet's today");
        }
        periods.requireOpen(sheetId, claim.getPeriodDate());
        RollupService.Snapshot before = rollup.capture(sheetId);
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, claim.getPersonId()));
        claim.deferUntil(until);
        claims.flush();
        auditClaim("CLAIM_DEFERRED", user, person, claim, claim.getNumber(), "until=" + until);
        rollup.record(sheetId, user, before);
        return claim;
    }

    /** Give a claim being settled (or approved) the next number in its sequence, by the date placing it
     *  now (its due-by); a claim already numbered (before numbering moved to settlement) keeps its number. */
    private String numberOnSettle(String sheetId, Claim claim) {
        if (claim.getNumber() == null) {
            claim.setNumber(sheets.nextClaimNumber(sheetId, claim.getPeriodDate()));
        }
        return claim.getNumber();
    }

    /** The claims a split made: the original (with the rest of its amount) and the new claim. */
    public record Split(Claim original, Claim added) {
    }

    /** Split an OPEN claim: it keeps the rest of its amount and loses any figure a statement bound it to;
     *  a new OPEN claim with the split-off amount, the same date and note, no number (until settled), opened by the
     *  user and due by the terms in force on the date, lists as the person's newest, naming the original's
     *  number as split-from. Refused (writing nothing) for a claim that is not OPEN or is deferred, one in a
     *  closed period, an amount not more than 0.00 and less than the claim's, or a user whose role may not
     *  open a claim. */
    @Transactional
    public Split split(String sheetId, String user, Long id, BigDecimal amount) {
        viewers.requireEditor(sheetId, user);
        LocalDate today = sheets.today(sheetId);
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ClaimNotFoundException(sheetId, id));
        String by = user.trim();
        if (!access.may(sheetId, by, Action.open)) {
            throw new ActionRefusedException("Your role may not open a claim, so may not split one");
        }
        if (claim.getStatus() != ClaimStatus.OPEN) {
            throw new InvalidSplitException("Only an OPEN claim can be split; claim " + id + " is " + claim.getStatus());
        }
        if (claim.isDeferredOn(today)) {
            throw new InvalidSplitException("Claim " + id + " is deferred and cannot be split");
        }
        if (amount == null || amount.signum() <= 0 || amount.compareTo(claim.getAmount()) >= 0) {
            throw new InvalidSplitException("A split amount is more than 0.00 and less than the claim's amount");
        }
        periods.requireOpen(sheetId, claim.getPeriodDate());
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, claim.getPersonId()));
        LocalDate on = claim.getDate();
        LocalDate dueBy = dueByFor(sheetId, person, on);
        RollupService.Snapshot before = rollup.capture(sheetId);
        claim.splitOff(amount.setScale(2));
        Claim added = new Claim(sheetId, person.getId(), amount.setScale(2), on, claim.getNote(), null,
                claims.nextListOrder(), dueBy);
        added.setTerms(termsFor(sheetId, person));
        added.changeStatus(ClaimStatus.OPEN);
        added.setOpenedBy(by);
        added.setSplitFrom(claim.getNumber());
        added.setTags(String.join(",", claim.getTags()));
        if (periods.inSoftClosed(sheetId, dueBy)) {
            // its period (by its due-by) is soft-closed: it comes in as a late entry
            added.markLateEntry();
        }
        added = claims.saveAndFlush(added);
        // the new claim has no number until it is settled
        auditClaim("CLAIM_SPLIT", user, person, claim, claim.getNumber(), "into=");
        logStatus(user, person, added);
        auditClaim("CLAIM_OPENED", user, person, added, null);
        rollup.record(sheetId, user, before);
        return new Split(claim, added);
    }

    /** Part-settle an OPEN claim: the amount is split off exactly as {@link #split} does, and the new
     *  claim settled at once by the user exactly as a settle does (PENDING when the clerk limit says so).
     *  The four-eyes and proof rules are judged on the original claim (as it was before the split); the
     *  new claim's opener (the user) may still settle it. A refused split or settle refuses the whole
     *  action, writing nothing. */
    @Transactional
    public Split partSettle(String sheetId, String user, Long id, BigDecimal amount) {
        viewers.requireEditor(sheetId, user);
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ClaimNotFoundException(sheetId, id));
        String by = user.trim();
        if (!access.may(sheetId, by, Action.settle)) {
            throw new ActionRefusedException("Your role may not settle a claim");
        }
        if (claim.getStatus() == ClaimStatus.OPEN && !claim.isDeferredOn(sheets.today(sheetId))) {
            if (claim.isOpenedOrEditedBy(by)) {
                throw new SelfSettleException(id, by);
            }
            Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                    .orElseThrow(() -> new PersonNotFoundException(sheetId, claim.getPersonId()));
            requireProof(sheetId, person, claim, rollup.due(sheetId, person, claim));
        }
        Split split = split(sheetId, user, id, amount);
        Claim settled = changeStatus(sheetId, user, split.added().getId(), ClaimStatus.SETTLED, null, null, true, null);
        return new Split(split.original(), settled);
    }

    /** A steward's approval of a PENDING claim: it becomes SETTLED, its due frozen as it is now (its
     *  bound figure, or else its live one, with its late charge). Refused for a clerk and for whoever opened the claim. */
    @Transactional
    public Claim approve(String sheetId, String user, Long id) {
        viewers.requireEditor(sheetId, user);
        Claim claim = pending(sheetId, id);
        String by = user.trim();
        requireApprover(sheetId, by, claim);
        if (claim.isOpenedOrEditedBy(by)) {
            throw new ApprovalRefusedException("Claim " + id + " was opened or last edited by " + by
                    + ", who cannot approve it");
        }
        RollupService.Snapshot before = rollup.capture(sheetId);
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, claim.getPersonId()));
        BigDecimal dueNow = rollup.due(sheetId, person, claim);
        requireProof(sheetId, person, claim, dueNow);
        claim.changeStatus(ClaimStatus.SETTLED);
        claim.setSettledDue(dueNow);
        numberOnSettle(sheetId, claim);
        claims.flush();
        logStatus(user, person, claim);
        auditClaim("CLAIM_APPROVED", user, person, claim, claim.getNumber(), "due=" + text(dueNow));
        notifyWatchers(user, person, claim.getNumber());
        rollup.record(sheetId, user, before);
        return claim;
    }

    /** A steward's review of a REVIEW claim: it becomes OPEN, still without a number until it is settled
     *  (CLAIM_REVIEWED, then CLAIM_OPENED). Refused for anyone but a steward, any other status, or a
     *  claim dated in a closed period. Who opened it stays as it was. */
    @Transactional
    public Claim review(String sheetId, String user, Long id) {
        viewers.requireEditor(sheetId, user);
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ClaimNotFoundException(sheetId, id));
        String by = user.trim();
        if (access.roleOf(sheetId, by) != Role.steward) {
            throw new ReviewRefusedException("Only a steward reviews a claim");
        }
        if (claim.getStatus() != ClaimStatus.REVIEW) {
            throw new ClaimStatusConflictException(id, claim.getStatus(), ClaimStatus.OPEN);
        }
        periods.requireOpen(sheetId, claim.getPeriodDate());
        RollupService.Snapshot before = rollup.capture(sheetId);
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, claim.getPersonId()));
        claim.changeStatus(ClaimStatus.OPEN);
        claims.flush();
        logStatus(user, person, claim);
        auditClaim("CLAIM_REVIEWED", user, person, claim, claim.getNumber());
        auditClaim("CLAIM_OPENED", user, person, claim, claim.getNumber());
        rollup.record(sheetId, user, before);
        return claim;
    }

    /** A steward's re-settle of a SETTLED claim: its due is frozen again at the figure it would have
     *  today as an OPEN claim bound by no statement (today's rates, grades, floor and late charge).
     *  Refused for anyone but a steward, any other status, or a claim dated in a closed period. */
    @Transactional
    public Claim resettle(String sheetId, String user, Long id) {
        viewers.requireEditor(sheetId, user);
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ClaimNotFoundException(sheetId, id));
        String by = user.trim();
        if (access.roleOf(sheetId, by) != Role.steward) {
            throw new ResettleRefusedException("Only a steward re-settles a claim");
        }
        if (claim.getStatus() != ClaimStatus.SETTLED) {
            throw new ClaimStatusConflictException(id, claim.getStatus(), ClaimStatus.SETTLED);
        }
        periods.requireOpen(sheetId, claim.getPeriodDate());
        RollupService.Snapshot before = rollup.capture(sheetId);
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, claim.getPersonId()));
        BigDecimal old = claim.getSettledDue();
        BigDecimal now = rollup.openDue(sheetId, person, claim);
        claim.setSettledDue(now);
        claims.flush();
        logStatus(user, person, claim);
        auditClaim("CLAIM_RESETTLED", user, person, claim, claim.getNumber(), "old=" + text(old),
                "new=" + text(now));
        notifyWatchers(user, person, claim.getNumber());
        rollup.record(sheetId, user, before);
        return claim;
    }

    /** A steward's rejection of a PENDING claim, with a reason: it is OPEN again, still bound by its
     *  person's last statement if that statement bound it. Refused for a clerk or a blank reason. */
    @Transactional
    public Claim reject(String sheetId, String user, Long id, String reason) {
        viewers.requireEditor(sheetId, user);
        Claim claim = pending(sheetId, id);
        String by = user.trim();
        requireApprover(sheetId, by, claim);
        if (reason == null || reason.isBlank()) {
            throw new InvalidRejectionException("A rejection needs a reason");
        }
        RollupService.Snapshot before = rollup.capture(sheetId);
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, claim.getPersonId()));
        claim.changeStatus(ClaimStatus.OPEN);
        claims.flush();
        logStatus(user, person, claim);
        auditClaim("CLAIM_REJECTED", user, person, claim, claim.getNumber(), "reason=" + reason.trim());
        rollup.record(sheetId, user, before);
        return claim;
    }

    /** A steward's move of a DRAFT, OPEN or PENDING claim to another person on the sheet: it keeps its
     *  date but takes the next number in the sequence it would be numbered in now (a DRAFT, having none,
     *  gets none; the old number is never given again), loses any figure a statement bound it to, and lists as its new person's newest
     *  claim. Refused for a clerk, a SETTLED or VOID claim, a claim dated after the new person's
     *  retirement, or a move to the person it already has. */
    @Transactional
    public Claim reassign(String sheetId, String user, Long id, Long toPersonId) {
        return reassign(sheetId, user, id, toPersonId, false);
    }

    /** {@link #reassign(String, String, Long, Long)}, where a bulk move (`toSame`) may also move a claim
     *  to the person it already has: it then re-lists as their newest, takes the next number in its
     *  sequence (when it has one) and loses any statement binding. */
    @Transactional
    public Claim reassign(String sheetId, String user, Long id, Long toPersonId, boolean toSame) {
        viewers.requireEditor(sheetId, user);
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ClaimNotFoundException(sheetId, id));
        String by = user.trim();
        if (!access.may(sheetId, by, Action.reassign)) {
            throw new ReassignRefusedException("Your role may not move a claim to another person");
        }
        Person from = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, claim.getPersonId()));
        Person to = people.findByIdAndSheetId(toPersonId, sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, toPersonId));
        if (!toSame && to.getId().equals(from.getId())) {
            throw new ClaimNotMovableException("Claim " + id + " already belongs to " + to.getName());
        }
        periods.requireOpen(sheetId, claim.getPeriodDate());
        to.requireClaimable(claim.getDate());
        RollupService.Snapshot before = rollup.capture(sheetId);
        claim.reassign(to.getId(), claims.nextListOrder());
        if (claim.getNumber() != null) {
            // moved (even to the same person, in bulk): it takes the next number in its sequence; the old one is never reused
            claim.setNumber(sheets.nextClaimNumber(sheetId, claim.getPeriodDate()));
        }
        claims.flush();
        auditClaim("CLAIM_REASSIGNED", user, to, claim, claim.getNumber(),
                "from=" + from.getName(), "to=" + to.getName());
        rollup.record(sheetId, user, before);
        return claim;
    }

    /** A steward's re-date of an OPEN or PENDING claim: its due-by stays as it was fixed and a figure a
     *  statement bound stays bound, and so does its period (by its due-by) and number. Refused (writing
     *  nothing) for anyone but a steward, any other status, a claim whose due-by is inside a closed period,
     *  or a new date after the person's retirement. */
    @Transactional
    public Claim redate(String sheetId, String user, Long id, LocalDate date) {
        viewers.requireEditor(sheetId, user);
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ClaimNotFoundException(sheetId, id));
        String by = user.trim();
        if (access.roleOf(sheetId, by) != Role.steward) {
            throw new RedateRefusedException("Only a steward re-dates a claim");
        }
        if (claim.getStatus() != ClaimStatus.OPEN && claim.getStatus() != ClaimStatus.PENDING) {
            throw new InvalidRedateException("Only an OPEN or PENDING claim can be re-dated; claim " + id + " is "
                    + claim.getStatus());
        }
        // the re-date leaves its due-by, so its period, as it is
        periods.requireOpen(sheetId, claim.getPeriodDate());
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, claim.getPersonId()));
        person.requireClaimable(date);
        LocalDate old = claim.getDate();
        RollupService.Snapshot before = rollup.capture(sheetId);
        claim.redate(date);
        claims.flush();
        auditClaim("CLAIM_REDATED", user, person, claim, claim.getNumber(), "old=" + old, "new=" + date);
        rollup.record(sheetId, user, before);
        return claim;
    }

    /** A steward's direct setting of a DRAFT, OPEN or PENDING claim's due-by: it stays as set (a holiday
     *  added later does not move it), and its overdue state, late charge, grace and period follow it
     *  (CLAIM_DUE_BY_SET naming the claim, then old= and new=). Refused (writing nothing) for anyone
     *  but a steward, any other status, or a claim whose period, or the new date's, is closed. */
    @Transactional
    public Claim setDueBy(String sheetId, String user, Long id, LocalDate dueBy) {
        viewers.requireEditor(sheetId, user);
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ClaimNotFoundException(sheetId, id));
        String by = user.trim();
        if (access.roleOf(sheetId, by) != Role.steward) {
            throw new DueBySetRefusedException("Only a steward sets a claim's due-by");
        }
        ClaimStatus status = claim.getStatus();
        if (status != ClaimStatus.DRAFT && status != ClaimStatus.OPEN && status != ClaimStatus.PENDING) {
            throw new InvalidDueBySetException("Only a DRAFT, OPEN or PENDING claim's due-by can be set; claim "
                    + id + " is " + status);
        }
        // the claim leaves its period for the new date's: neither may be closed
        periods.requireOpen(sheetId, claim.getPeriodDate());
        periods.requireOpen(sheetId, dueBy);
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, claim.getPersonId()));
        LocalDate old = claim.getDueBy();
        RollupService.Snapshot before = rollup.capture(sheetId);
        claim.setDueBy(dueBy);
        claims.flush();
        auditClaim("CLAIM_DUE_BY_SET", user, person, claim, claim.getNumber(), "old=" + old, "new=" + dueBy);
        rollup.record(sheetId, user, before);
        return claim;
    }

    /** A steward's waiver of an OPEN or PENDING claim's late charge: it bears none from then on, whatever
     *  its overdue state (CLAIM_WAIVED naming the claim). Refused for anyone but a steward, any other
     *  status, or a claim already waived. */
    @Transactional
    public Claim waive(String sheetId, String user, Long id) {
        viewers.requireEditor(sheetId, user);
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ClaimNotFoundException(sheetId, id));
        String by = user.trim();
        if (access.roleOf(sheetId, by) != Role.steward) {
            throw new WaiveRefusedException("Only a steward waives a claim's late charge");
        }
        if (claim.getStatus() != ClaimStatus.OPEN && claim.getStatus() != ClaimStatus.PENDING) {
            throw new InvalidWaiverException("Only an OPEN or PENDING claim's late charge can be waived; claim "
                    + id + " is " + claim.getStatus());
        }
        if (claim.isWaived()) {
            throw new InvalidWaiverException("Claim " + id + "'s late charge is already waived");
        }
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, claim.getPersonId()));
        RollupService.Snapshot before = rollup.capture(sheetId);
        claim.waive();
        claims.flush();
        auditClaim("CLAIM_WAIVED", user, person, claim, claim.getNumber());
        rollup.record(sheetId, user, before);
        return claim;
    }

    /** A steward's assignment of a REVIEW claim's review to a user (REVIEW_ASSIGNED naming the claim, ending
     *  user=&lt;user&gt;). Refused (writing nothing) for anyone but a steward, any other status, or a blank user. */
    @Transactional
    public Claim assignReview(String sheetId, String user, Long id, String assignee) {
        viewers.requireEditor(sheetId, user);
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ClaimNotFoundException(sheetId, id));
        String by = user.trim();
        if (access.roleOf(sheetId, by) != Role.steward) {
            throw new ReviewRefusedException("Only a steward assigns a claim's review");
        }
        if (claim.getStatus() != ClaimStatus.REVIEW) {
            throw new InvalidReviewAssignmentException("Only a REVIEW claim's review can be assigned; claim " + id
                    + " is " + claim.getStatus());
        }
        if (assignee == null || assignee.isBlank()) {
            throw new InvalidReviewAssignmentException("A review is assigned to a user");
        }
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, claim.getPersonId()));
        claim.assignReview(assignee.trim());
        claims.flush();
        auditClaim("REVIEW_ASSIGNED", user, person, claim, claim.getNumber(), "user=" + assignee.trim());
        return claim;
    }

    /** Hold an OPEN or PENDING claim, or release it when held (CLAIM_HELD or CLAIM_RELEASED naming the
     *  claim): a held claim still counts in every total. Refused for any other status. */
    @Transactional
    public Claim toggleHold(String sheetId, String user, Long id) {
        viewers.requireEditor(sheetId, user);
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ClaimNotFoundException(sheetId, id));
        if (claim.getStatus() != ClaimStatus.OPEN && claim.getStatus() != ClaimStatus.PENDING) {
            throw new InvalidClaimHoldException("Only an OPEN or PENDING claim can be held or released; claim "
                    + id + " is " + claim.getStatus());
        }
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, claim.getPersonId()));
        RollupService.Snapshot before = rollup.capture(sheetId);
        claim.toggleHeld();
        claims.flush();
        auditClaim(claim.isHeld() ? "CLAIM_HELD" : "CLAIM_RELEASED", user, person, claim, claim.getNumber());
        rollup.record(sheetId, user, before);
        return claim;
    }

    /**
     * Share a claim with another person on the sheet: they hold `share` percent (two decimals) of its due,
     * and CLAIM_SHARED is written. Refused (writing nothing) for a viewer, the claim's own person, a person
     * already holding a share of it, a share not more than 0.00, shares that would total more than 100.00,
     * or a SETTLED, VOID or DELETED claim.
     */
    @Transactional
    public Claim share(String sheetId, String user, Long id, Long personId, BigDecimal share) {
        viewers.requireEditor(sheetId, user);
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ClaimNotFoundException(sheetId, id));
        ClaimStatus status = claim.getStatus();
        if (status == ClaimStatus.SETTLED || status == ClaimStatus.VOID || status == ClaimStatus.DELETED) {
            throw new ClaimNotShareableException("A " + status + " claim cannot be shared");
        }
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, claim.getPersonId()));
        Person holder = people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, personId));
        if (holder.getId().equals(person.getId())) {
            throw new InvalidShareException("The claim's own person cannot hold a share of it");
        }
        if (share.signum() <= 0) {
            throw new InvalidShareException("A share must be more than 0.00");
        }
        List<ClaimShare> held = shares.findBySheetIdAndClaimIdOrderByIdAsc(sheetId, id);
        if (held.stream().anyMatch(s -> s.getPersonId().equals(personId))) {
            throw new InvalidShareException(holder.getName() + " already holds a share of the claim");
        }
        BigDecimal total = held.stream().map(ClaimShare::getShare).reduce(share, BigDecimal::add);
        if (total.compareTo(new BigDecimal("100.00")) > 0) {
            throw new InvalidShareException("The claim's shares cannot total more than 100.00");
        }
        RollupService.Snapshot before = rollup.capture(sheetId);
        shares.saveAndFlush(new ClaimShare(sheetId, id, personId, share.setScale(2)));
        auditClaim("CLAIM_SHARED", user, person, claim, claim.getNumber(), "with=" + holder.getName(),
                "share=" + share.setScale(2).toPlainString());
        rollup.record(sheetId, user, before);
        return claim;
    }

    /** The sheet's claim shares, by claim id, each claim's in the order they were added. */
    @Transactional(readOnly = true)
    public Map<Long, List<ClaimController.ClaimView.Share>> shares(String sheetId) {
        Map<Long, String> names = new HashMap<>();
        for (Person p : people.findBySheetIdOrderByListPositionAscIdAsc(sheetId)) {
            names.put(p.getId(), p.getName());
        }
        Map<Long, List<ClaimController.ClaimView.Share>> byClaim = new HashMap<>();
        for (ClaimShare s : shares.findBySheetIdOrderByIdAsc(sheetId)) {
            byClaim.computeIfAbsent(s.getClaimId(), k -> new ArrayList<>())
                    .add(new ClaimController.ClaimView.Share(s.getPersonId(), names.getOrDefault(s.getPersonId(), ""),
                            s.getShare().setScale(2).toPlainString()));
        }
        return byClaim;
    }

    /** Comment a claim: the comment is kept with the user and the sheet's today, and COMMENT_ADDED is
     *  written. Refused (writing nothing) for an empty comment, a viewer or an archived sheet. */
    @Transactional
    public Claim comment(String sheetId, String user, Long id, String text) {
        viewers.requireEditor(sheetId, user);
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ClaimNotFoundException(sheetId, id));
        String value = text == null ? "" : text.trim();
        if (value.isEmpty()) {
            throw new InvalidCommentException("A comment cannot be empty");
        }
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, claim.getPersonId()));
        comments.saveAndFlush(new ClaimComment(sheetId, id, user.trim(), sheets.today(sheetId), value));
        auditClaim("COMMENT_ADDED", user, person, claim, claim.getNumber(), "text=" + value);
        return claim;
    }

    /** Add a line to a DRAFT claim: its amount becomes its lines' quantities times unit amounts added up,
     *  and CLAIM_LINE_ADDED is written. Adding a line counts as editing the claim. Refused (writing
     *  nothing) for a viewer, no label, a quantity not at least 1, a unit amount below 0.00, a claim not
     *  a DRAFT, one in a closed period, or one another user holds open. */
    @Transactional
    public Claim addLine(String sheetId, String user, Long id, String label, int qty, BigDecimal unit) {
        viewers.requireEditor(sheetId, user);
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ClaimNotFoundException(sheetId, id));
        String value = label == null ? "" : label.trim();
        if (value.isEmpty()) {
            throw new InvalidClaimLineException("A line needs a label");
        }
        if (qty < 1) {
            throw new InvalidClaimLineException("A line's quantity is a whole number, at least 1");
        }
        if (unit == null || unit.signum() < 0) {
            throw new InvalidClaimLineException("A line's unit amount is a number with up to two decimals");
        }
        if (claim.getStatus() != ClaimStatus.DRAFT) {
            throw new ClaimNotEditableException(id, claim.getStatus());
        }
        if (claim.isLockedFor(user.trim())) {
            throw new ClaimLockedException(id, claim.getLockedBy());
        }
        periods.requireOpen(sheetId, claim.getPeriodDate());
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, claim.getPersonId()));
        RollupService.Snapshot before = rollup.capture(sheetId);
        ClaimLine line = lines.saveAndFlush(new ClaimLine(sheetId, id, value, qty, unit));
        claim.update(linesTotal(lines.findBySheetIdAndClaimIdOrderByIdAsc(sheetId, id)), claim.getDate(),
                claim.getNote(), claim.getCorrects());
        claim.setEditedBy(user.trim());
        claims.flush();
        auditClaim("CLAIM_LINE_ADDED", user, person, claim, claim.getNumber(), "label=" + value,
                "qty=" + qty, "unit=" + line.getUnit().toPlainString());
        rollup.record(sheetId, user, before);
        return claim;
    }

    /** The lines' quantities times their unit amounts, added up. */
    private static BigDecimal linesTotal(List<ClaimLine> of) {
        BigDecimal total = BigDecimal.ZERO.setScale(2);
        for (ClaimLine l : of) {
            total = total.add(l.total());
        }
        return total;
    }

    /** The sheet's claim lines: each claim's, oldest first, as shown. */
    @Transactional(readOnly = true)
    public Map<Long, List<String>> lines(String sheetId) {
        Map<Long, List<String>> byClaim = new HashMap<>();
        for (ClaimLine l : lines.findBySheetIdOrderByIdAsc(sheetId)) {
            byClaim.computeIfAbsent(l.getClaimId(), k -> new ArrayList<>()).add(l.line());
        }
        return byClaim;
    }

    /** One claim's lines, oldest first, as shown. */
    @Transactional(readOnly = true)
    public List<String> lines(String sheetId, Long claimId) {
        return lines.findBySheetIdAndClaimIdOrderByIdAsc(sheetId, claimId).stream().map(ClaimLine::line).toList();
    }

    /** The sheet's claim comments: each claim's lines, oldest first. */
    @Transactional(readOnly = true)
    public Map<Long, List<String>> comments(String sheetId) {
        Map<Long, List<String>> byClaim = new HashMap<>();
        for (ClaimComment c : comments.findBySheetIdOrderByIdAsc(sheetId)) {
            byClaim.computeIfAbsent(c.getClaimId(), k -> new ArrayList<>()).add(c.line());
        }
        return byClaim;
    }

    /** One claim's comment lines, oldest first. */
    @Transactional(readOnly = true)
    public List<String> comments(String sheetId, Long claimId) {
        return comments.findBySheetIdAndClaimIdOrderByIdAsc(sheetId, claimId).stream().map(ClaimComment::line).toList();
    }

    /** The sheet's claim status logs: each claim's lines, oldest first. */
    @Transactional(readOnly = true)
    public Map<Long, List<String>> logs(String sheetId) {
        Map<Long, List<String>> byClaim = new HashMap<>();
        for (ClaimLogEntry entry : log.findBySheetIdOrderByIdAsc(sheetId)) {
            byClaim.computeIfAbsent(entry.getClaimId(), k -> new ArrayList<>()).add(entry.text());
        }
        return byClaim;
    }

    /** One claim's status log lines, oldest first. */
    @Transactional(readOnly = true)
    public List<String> log(String sheetId, Long claimId) {
        return log.findBySheetIdAndClaimIdOrderByIdAsc(sheetId, claimId).stream().map(ClaimLogEntry::text).toList();
    }

    /** Log the status the claim now has: by the user, on the sheet's today, with its due as computed now. */
    private void logStatus(String user, Person person, Claim claim) {
        String sheetId = claim.getSheetId();
        BigDecimal due = rollup.due(sheetId, person, claim);
        log.save(new ClaimLogEntry(sheetId, claim.getId(), claim.getStatus(), user.trim(),
                sheets.today(sheetId), due == null ? "n/a" : due.setScale(2).toPlainString()));
    }

    /** The PENDING claim; refused when it is in any other status or dated in a closed period. */
    private Claim pending(String sheetId, Long id) {
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ClaimNotFoundException(sheetId, id));
        if (claim.getStatus() != ClaimStatus.PENDING) {
            throw new ClaimStatusConflictException(id, claim.getStatus(), ClaimStatus.SETTLED);
        }
        periods.requireOpen(sheetId, claim.getPeriodDate());
        return claim;
    }

    /** Refused unless the user is a steward or the named approver of the claim's person. */
    private void requireApprover(String sheetId, String user, Claim claim) {
        boolean named = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .map(p -> p.isApprover(user)).orElse(false);
        if (!named) {
            requireSteward(sheetId, user);
        }
    }

    private void requireSteward(String sheetId, String user) {
        if (access.roleOf(sheetId, user) != Role.steward) {
            throw new ApprovalRefusedException("Only a steward approves or rejects a pending claim");
        }
    }

    private static String text(BigDecimal due) {
        return due == null ? "n/a" : due.toPlainString();
    }

    /**
     * A negative amount (a correction) must name, by number, a SETTLED claim of the same person; a
     * corrected number is only given with a negative amount. Refused otherwise.
     */
    private void requireValidCorrection(String sheetId, Long personId, BigDecimal amount, String corrects,
            Long self) {
        if (amount.signum() >= 0) {
            if (corrects != null) {
                throw new InvalidCorrectionException("Only a negative amount (a correction) corrects a claim");
            }
            return;
        }
        if (corrects == null) {
            throw new InvalidCorrectionException("A negative amount must name the settled claim it corrects");
        }
        List<Claim> theirs = claims.findBySheetIdAndPersonIdOrderByIdDesc(sheetId, personId);
        Claim target = theirs.stream()
                .filter(c -> corrects.equals(c.getNumber()) && c.getStatus() == ClaimStatus.SETTLED)
                .findFirst()
                .orElseThrow(() -> new InvalidCorrectionException(
                        "Claim number " + corrects + " is not a settled claim of the same person"));
        BigDecimal remains = remainingOf(target, theirs, self);
        if (amount.negate().compareTo(remains) > 0) {
            throw new InvalidCorrectionException("A correction of " + amount.negate().toPlainString()
                    + " exceeds the " + remains.toPlainString() + " that remains of claim " + corrects);
        }
    }

    /** What remains of a corrected claim: its amount less the amounts of the corrections made against
     *  it (VOID or DELETED ones, and the claim `self` being edited, left out). */
    private static BigDecimal remainingOf(Claim target, List<Claim> theirs, Long self) {
        BigDecimal remains = target.getAmount();
        for (Claim c : theirs) {
            if (target.getNumber().equals(c.getCorrects()) && !c.getId().equals(self)
                    && c.getStatus() != ClaimStatus.VOID && c.getStatus() != ClaimStatus.DELETED) {
                remains = remains.add(c.getAmount());
            }
        }
        return remains;
    }

    /** One NOTIFY line per user watching the person, in the order they started watching. */
    private void notifyWatchers(String user, Person person, String number) {
        for (PersonWatch w : watches.findByPersonIdOrderByIdAsc(person.getId())) {
            audit.change("NOTIFY", person.getSheetId(), user, "user=" + w.getUser(), "person=" + person.getName(),
                    "number=" + number);
        }
    }

    /** Every tag ever used on the sheet, sorted. */
    @Transactional(readOnly = true)
    public List<String> tags(String sheetId) {
        return tags.findBySheetIdOrderByTagAsc(sheetId).stream().map(SheetTag::getTag).toList();
    }

    /** Keeps each of the claim's tags among the sheet's tags ever used. */
    private void noteTags(String sheetId, Claim claim) {
        for (String tag : claim.getTags()) {
            if (!tags.existsBySheetIdAndTag(sheetId, tag)) {
                tags.saveAndFlush(new SheetTag(sheetId, tag));
            }
        }
    }

    /**
     * The claim's timeline: the sheet's audit lines about it, newest first, exactly as the file holds
     * them. A numbered claim's lines are those carrying number=&lt;its number&gt;; an unnumbered claim's
     * are those naming its person, amount and date together (and carrying no number).
     */
    @Transactional(readOnly = true)
    public List<String> timeline(String sheetId, Long id) {
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ClaimNotFoundException(sheetId, id));
        List<String> lines = new ArrayList<>(audit.linesOf(sheetId));
        java.util.Collections.reverse(lines);
        String number = claim.getNumber();
        if (number != null && !number.isBlank()) {
            String field = "number=" + number;
            return lines.stream().filter(l -> hasField(l, field)).toList();
        }
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, claim.getPersonId()));
        String together = " person=" + person.getName()
                + " amount=" + claim.getAmount().setScale(2).toPlainString()
                + " date=" + claim.getDate();
        return lines.stream()
                .filter(l -> (l + " ").contains(together + " ") && !l.contains(" number="))
                .toList();
    }

    /** Whether the line carries exactly this key=value field. */
    private static boolean hasField(String line, String field) {
        return (line + " ").contains(" " + field + " ");
    }

    private void auditClaim(String event, String user, Person person, Claim claim) {
        auditClaim(event, user, person, claim, claim.getNumber());
    }

    /** Records a claim change: the person's name, the amount with two decimals, the date and its number if any. */
    private void auditClaim(String event, String user, Person person, Claim claim, String number,
            String... extra) {
        List<String> fields = new ArrayList<>();
        fields.add("person=" + person.getName());
        fields.add("amount=" + claim.getAmount().setScale(2).toPlainString());
        fields.add("date=" + claim.getDate());
        if (number != null) {
            fields.add("number=" + number);
        }
        fields.addAll(List.of(extra));
        audit.change(event, claim.getSheetId(), user, fields.toArray(String[]::new));
    }

    /** The claim's live figure: its amount at the grade's rate in force on its date; null (n/a) when none. */
    public BigDecimal liveDue(String sheetId, Person person, Claim claim) {
        return rollup.liveDue(sheetId, person, claim);
    }

    /** The figure the claim shows: fixed when settled, bound when stated, else live; null for n/a. */
    public BigDecimal figure(String sheetId, Person person, Claim claim) {
        if (claim.getSettledDue() != null) {
            return claim.getSettledDue();
        }
        if (claim.isBound()) {
            return claim.getStatedDue();
        }
        return liveDue(sheetId, person, claim);
    }


    /** Refuse opening the claim when the sheet has a maximum of open claims per person and its person
     *  already has that many OPEN or PENDING claims. */
    private void requireUnderMaxOpen(String sheetId, Claim claim) {
        Integer max = sheets.find(sheetId).getMaxOpen();
        if (max == null) {
            return;
        }
        long held = claims.findBySheetIdAndPersonIdOrderByIdDesc(sheetId, claim.getPersonId()).stream()
                .filter(c -> !c.getId().equals(claim.getId()) && c.getStatus().isOutstanding())
                .count();
        if (held >= max) {
            throw new MaxOpenReachedException("The person already has " + held
                    + " open claims, the sheet's maximum");
        }
    }
}
