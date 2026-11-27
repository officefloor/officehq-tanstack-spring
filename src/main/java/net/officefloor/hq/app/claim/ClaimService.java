package net.officefloor.hq.app.claim;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import net.officefloor.hq.app.AuditEvent;
import net.officefloor.hq.app.access.AccessService;
import net.officefloor.hq.app.holiday.HolidayService;
import net.officefloor.hq.app.period.PeriodService;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.person.PersonService;
import net.officefloor.hq.app.rate.RateRepository;
import net.officefloor.hq.app.voidreason.VoidReasonService;
import org.springframework.context.ApplicationEventPublisher;
import net.officefloor.hq.app.sheet.SheetService;
import net.officefloor.hq.app.sheet.TodayChanged;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import net.officefloor.hq.app.rollup.RollupService;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class ClaimService {

    private final ClaimRepository claims;
    private final PersonRepository people;
    private final RateRepository rates;
    private final SheetService sheets;
    private final ApplicationEventPublisher events;
    private final RollupService rollup;
    private final PeriodService periods;
    private final AccessService access;
    private final ClaimLogRepository logs;
    private final PersonService watchers;
    private final HolidayService holidays;
    private final SheetTagRepository tags;
    private final VoidReasonService voidReasons;
    private final ClaimCommentRepository comments;
    private final ClaimLineRepository lines;
    private final ClaimShareRepository shares;

    public ClaimService(ClaimRepository claims, PersonRepository people, RateRepository rates, SheetService sheets,
            ApplicationEventPublisher events, RollupService rollup, PeriodService periods, AccessService access,
            ClaimLogRepository logs, PersonService watchers, HolidayService holidays, SheetTagRepository tags,
            VoidReasonService voidReasons, ClaimCommentRepository comments, ClaimLineRepository lines,
            ClaimShareRepository shares) {
        this.shares = shares;
        this.comments = comments;
        this.lines = lines;
        this.voidReasons = voidReasons;
        this.tags = tags;
        this.holidays = holidays;
        this.watchers = watchers;
        this.logs = logs;
        this.access = access;
        this.periods = periods;
        this.rollup = rollup;
        this.claims = claims;
        this.people = people;
        this.rates = rates;
        this.sheets = sheets;
        this.events = events;
    }

    /** Every claim on the sheet, newest first. */
    @Transactional(readOnly = true)
    public List<Claim> list(String sheetId) {
        sheets.get(sheetId);
        return claims.findBySheetIdOrderByListSeqDesc(sheetId);
    }

    /** Add a claim to a person on the sheet; a missing date takes the sheet's entry date, else its today. */
    @Transactional
    public Claim add(String sheetId, Long personId, BigDecimal amount, LocalDate date, String note, String user) {
        return add(sheetId, personId, amount, date, note, null, null, user);
    }

    /** Add a claim carrying an external reference (null: none) to a person on the sheet. */
    @Transactional
    public Claim add(String sheetId, Long personId, BigDecimal amount, LocalDate date, String note, String corrects,
            String user) {
        return add(sheetId, personId, amount, date, note, corrects, null, user);
    }

    /**
     * Add a claim to a person on the sheet; a missing date takes the sheet's entry date, else its today. A negative amount
     * is a correction, allowed only when {@code corrects} names a SETTLED claim of the same person.
     */
    @Transactional
    public Claim add(String sheetId, Long personId, BigDecimal amount, LocalDate date, String note, String corrects,
            String ref, String user) {
        return add(sheetId, personId, amount, date, note, corrects, ref, null, user);
    }

    /** As above, carrying tags (a comma separated text; null or blank: none). */
    @Transactional
    public Claim add(String sheetId, Long personId, BigDecimal amount, LocalDate date, String note, String corrects,
            String ref, String tagText, String user) {
        return rollup.tracking(sheetId, user, () -> {
            Person person = people.findByIdAndSheetId(personId, sheetId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
            LocalDate day = date != null ? date : sheets.entryDefault(sheetId);
            requireNotRetired(person, day);
            // A claim belongs to the period its due-by falls in: the due-by it would be fixed with,
            // by the terms in force on the day it is created (the sheet's today).
            int terms = termsFor(sheetId, person, sheets.today(sheetId));
            LocalDate dueBy = holidays.businessDaysAfter(sheetId, day, terms);
            periods.requireOpen(sheetId, dueBy);
            requireCorrects(sheetId, personId, amount, corrects, null);
            String reference = cleanRef(ref);
            requireRefUnused(sheetId, reference, null);
            Claim claim = new Claim(sheetId, personId, amount, day, clean(note));
            claim.setCorrects(amount.signum() < 0 ? corrects : null);
            claim.setRef(reference);
            claim.setTags(cleanTags(tagText));
            claim.setDueBy(dueBy);
            claim.setTerms(terms);
            claim.setListSeq(claims.nextListSeq());
            claim.setAddedSeq(claims.nextAddedSeq());
            claim.setLateEntry(periods.containing(sheetId, dueBy).filter(p -> p.isSoftClosed()).isPresent());
            Claim saved = claims.save(claim);
            recordTags(sheetId, saved.getTags());
            log(sheetId, user, person, saved);
            List<String> extra = new java.util.ArrayList<>();
            if (saved.getRef() != null) {
                extra.add("ref=" + saved.getRef());
            }
            if (saved.getTags() != null) {
                extra.add("tags=" + saved.getTags());
            }
            audit("CLAIM_ADDED", sheetId, user, person, saved, saved.getNumber(),
                    extra.isEmpty() ? null : String.join(" ", extra));
            if (saved.isLateEntry()) {
                audit("LATE_ENTRY", sheetId, user, person, saved, null, null);
            }
            return saved;
        });
    }

    /**
     * Change a draft claim's amount, date and note; a missing date takes the sheet's today. Any other
     * claim is refused: an open claim is changed by voiding it and adding a new one.
     */
    @Transactional
    public Claim update(String sheetId, Long id, BigDecimal amount, LocalDate date, String note, String corrects,
            String ref, String user) {
        Claim current = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
        return update(sheetId, id, amount, date, note, corrects, ref, current.getTags(), user);
    }

    /** As above, setting the claim's tags (a comma separated text; null or blank: none). */
    @Transactional
    public Claim update(String sheetId, Long id, BigDecimal amount, LocalDate date, String note, String corrects,
            String ref, String tagText, String user) {
        return rollup.tracking(sheetId, user, () -> {
            LocalDate today = sheets.today(sheetId);
            Claim claim = claims.findByIdAndSheetId(id, sheetId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
            if (claim.getStatus() != ClaimStatus.DRAFT) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "A " + claim.getStatus() + " claim cannot be edited");
            }
            requireNotLockedByOther(claim, user);
            LocalDate day = date != null ? date : today;
            // Its period follows its due-by, which an edit leaves as it was fixed.
            periods.requireOpen(sheetId, claim.getDueBy());
            // A claim with lines has their total as its amount: an edit cannot type another.
            List<ClaimLine> own = lines.findBySheetIdAndClaimIdOrderByIdAsc(sheetId, claim.getId());
            if (!own.isEmpty() && linesTotal(own).compareTo(amount) != 0) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                        "A claim with lines has their total as its amount");
            }
            requireNotRetired(people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person")), day);
            requireCorrects(sheetId, claim.getPersonId(), amount, corrects, claim.getId());
            String reference = cleanRef(ref);
            requireRefUnused(sheetId, reference, claim.getId());
            claim.setAmount(amount);
            claim.setRef(reference);
            claim.setTags(cleanTags(tagText));
            claim.setCorrects(amount.signum() < 0 ? corrects : null);
            claim.setDate(day);
            claim.setNote(clean(note));
            // Four eyes: whoever last edited a claim cannot also settle or approve it.
            claim.setEditedBy(user.strip());
            // A save closes the editor, so its lock goes with it.
            claim.setLockedBy(null);
            Claim saved = claims.save(claim);
            recordTags(sheetId, saved.getTags());
            Person person = people.findByIdAndSheetId(saved.getPersonId(), sheetId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
            audit("CLAIM_EDITED", sheetId, user, person, saved);
            return saved;
        });
    }

    /**
     * Open a claim's editor for the user: the claim is locked for every other user until the editor is
     * saved or cancelled, or the sheet's today changes. Refused, taking no lock, for a claim that cannot
     * be edited (not a DRAFT, or dated inside a closed period) and for one another user's editor locks.
     * Opening it again while the user holds its lock keeps the lock.
     */
    @Transactional
    public Claim lock(String sheetId, Long id, String user) {
        // The sheet is locked first (requireOpen), so two users opening one claim's editor take turns.
        periods.requireOpen(sheetId);
        Claim claim = claims.lockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
        if (claim.getStatus() != ClaimStatus.DRAFT) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "A " + claim.getStatus() + " claim cannot be edited");
        }
        periods.requireOpen(sheetId, claim.getDueBy());
        requireNotLockedByOther(claim, user);
        claim.setLockedBy(user.strip());
        return claims.save(claim);
    }

    /** Cancel the user's editor on a claim: its lock, if the user holds it, is released. */
    @Transactional
    public Claim unlock(String sheetId, Long id, String user) {
        Claim claim = claims.lockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
        if (user.strip().equals(claim.getLockedBy())) {
            claim.setLockedBy(null);
            return claims.save(claim);
        }
        return claim;
    }

    /** A new today releases every editor lock on the sheet's claims. Runs in the today change's transaction. */
    @EventListener
    public void unlockAll(TodayChanged changed) {
        for (Claim c : claims.findBySheetIdAndLockedByIsNotNull(changed.sheetId())) {
            c.setLockedBy(null);
            claims.save(c);
        }
    }

    private static void requireNotLockedByOther(Claim claim, String user) {
        if (claim.getLockedBy() != null && !claim.getLockedBy().equals(user.strip())) {
            throw new ResponseStatusException(HttpStatus.LOCKED,
                    "The claim is being edited by " + claim.getLockedBy());
        }
    }

    /**
     * Move a claim to a new status: DRAFT to OPEN, OPEN to SETTLED, DRAFT, OPEN or PENDING to VOID (and SETTLED
     * to VOID by a steward, see {@link #voidSettled}). Any
     * other move is refused and changes nothing, as is a move the user's role may not make (the sheet's
     * permission matrix for open, settle and void), and settling by the user who opened the claim. A
     * clerk's settle of a claim whose due is above the clerk limit sends it to PENDING instead, for a
     * steward to approve or reject.
     */
    @Transactional
    public Claim changeStatus(String sheetId, Long id, ClaimStatus next, String user) {
        return changeStatus(sheetId, id, next, user, null);
    }

    /**
     * As above, with the reason a void is given (null: none). While the sheet's list of void reasons is
     * not empty, a void needs one from it; a void without one, or with one not on the list, is refused.
     * The claim keeps the reason, and CLAIM_VOIDED ends with it.
     */
    @Transactional
    public Claim changeStatus(String sheetId, Long id, ClaimStatus next, String user, String voidReason) {
        return changeStatus(sheetId, id, next, user, voidReason, null);
    }

    /**
     * Settle a claim as of a date ({@code on}, worked out by {@link ClaimAsOfService#dueOn}): exactly as
     * settling it now, but the due frozen is its due as it stood at the end of that date, and
     * CLAIM_SETTLED ends with {@code on=<date>}.
     */
    @Transactional
    public Claim settleAsOf(String sheetId, Long id, String user, ClaimAsOfService.DueOn on) {
        return changeStatus(sheetId, id, ClaimStatus.SETTLED, user, null, on);
    }

    private Claim changeStatus(String sheetId, Long id, ClaimStatus next, String user, String voidReason,
            ClaimAsOfService.DueOn on) {
        // Locked first, so the figures before the change are read after any racing change commits.
        Claim claim = claims.lockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
        return rollup.tracking(sheetId, user, () -> {
            periods.requireOpen(sheetId, claim.getDueBy());
            if (next == ClaimStatus.VOID && claim.getStatus() == ClaimStatus.SETTLED) {
                return voidSettled(sheetId, claim, user, voidReason);
            }
            if (!claim.getStatus().canMoveTo(next)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "A " + claim.getStatus() + " claim cannot become " + next);
            }
            // The permission matrix decides which roles may open, settle or void a claim.
            access.require(sheetId, user, switch (next) {
                case OPEN -> "open";
                case SETTLED -> "settle";
                case VOID -> "void";
                default -> throw new IllegalStateException();
            });
            if (next == ClaimStatus.SETTLED && user.strip().equals(claim.getOpenedBy())) {
                // Four eyes: whoever opened a claim cannot also settle it.
                throw new ResponseStatusException(HttpStatus.CONFLICT, "The user who opened a claim cannot settle it");
            }
            if (next == ClaimStatus.SETTLED && user.strip().equals(claim.getEditedBy())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "The user who last edited a claim cannot settle it");
            }
            if (next == ClaimStatus.SETTLED && claim.isDeferredOn(sheets.today(sheetId))) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "A claim deferred until " + claim.getDeferredUntil() + " cannot be settled");
            }
            Person person = person(sheetId, claim);
            if (next == ClaimStatus.OPEN && person.flaggedOn(sheets.today(sheetId)) && !access.isSteward(sheetId, user)) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                        "Only a steward can open a claim of a flagged person");
            }
            if (next == ClaimStatus.SETTLED) {
                // Settled one at a time: no batch (a bulk settle sets its batch afterwards, see settleInBatch).
                claim.setSettleBatch(null);
                // The due is fixed now, as the claim shows it: its figure (the bound one if a statement binds
                // it, else its rate figure) with its late charge and floor frozen in; with no figure there is nothing to fix.
                BigDecimal due = on != null ? on.due() : rollup.due(sheetId, person, claim);
                // Before the clerk limit is considered: a claim that needs a proof never goes to PENDING without one.
                requireProof(sheetId, claim, due, "settled");
                if (!access.maySettle(sheetId, user, person.gradeOn(sheets.today(sheetId)), claim.getDate(), due)) {
                    // A clerk settles only a claim whose due is within the sheet's clerk limit; above it the
                    // claim waits, PENDING, for a steward, still held by its statement.
                    claim.setStatus(ClaimStatus.PENDING);
                    claim.setPendingOn(sheets.today(sheetId));
                    Claim saved = claims.save(claim);
                    log(sheetId, user, person, saved);
                    audit("CLAIM_PENDING", sheetId, user, person, saved);
                    return saved;
                }
                return settle(sheetId, user, person, claim, due, "CLAIM_SETTLED",
                        on == null ? null : "on=" + on.on());
            }
            if (next == ClaimStatus.OPEN && (claim.getNote() == null || claim.getNote().isBlank())
                    && sheets.get(sheetId).needsNote(claim.getDate(), rollup.due(sheetId, person, claim))) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                        "A claim whose due is above the note threshold cannot be opened without a note");
            }
            if (next == ClaimStatus.OPEN) {
                requireUnderCap(sheetId, claim);
                requireUnderMaxOpen(sheetId, claim);
            }
            String reason = next == ClaimStatus.VOID ? voidReasons.requireValid(sheetId, voidReason) : null;
            claim.setStatus(next);
            if (next == ClaimStatus.VOID) {
                claim.setVoidReason(reason);
            }
            if (next == ClaimStatus.OPEN
                    && sheets.get(sheetId).needsReview(claim.getDate(), rollup.due(sheetId, person, claim))) {
                // Above the review threshold in force on its date: it waits, unnumbered, for a steward's review.
                claim.setStatus(ClaimStatus.REVIEW);
                claim.setReviewOn(sheets.today(sheetId));
                claim.setOpenedBy(user.strip());
                Claim saved = claims.save(claim);
                log(sheetId, user, person, saved);
                audit("CLAIM_REVIEW", sheetId, user, person, saved, null, null);
                return saved;
            }
            String number = claim.getNumber();
            if (next == ClaimStatus.OPEN) {
                // An opened claim takes no number: it is given one when it is settled or approved.
                claim.setOpenedBy(user.strip());
            }
            // A voided claim keeps its number, which is never given to another claim.
            Claim saved = claims.save(claim);
            log(sheetId, user, person, saved);
            String event = switch (next) {
                case OPEN -> "CLAIM_OPENED";
                case VOID -> "CLAIM_VOIDED";
                default -> throw new IllegalStateException();
            };
            audit(event, sheetId, user, person, saved, number, reason == null ? null : "reason=" + reason);
            return saved;
        });
    }

    /**
     * Refuse opening the claim when the sheet has a maximum of open claims per person (not dated) and
     * the person already has that many OPEN or PENDING claims.
     */
    private void requireUnderMaxOpen(String sheetId, Claim claim) {
        Integer max = sheets.get(sheetId).getMaxOpen();
        if (max == null) {
            return;
        }
        long held = claims.findBySheetIdOrderByListSeqDesc(sheetId).stream()
                .filter(c -> !c.getId().equals(claim.getId()) && c.getPersonId().equals(claim.getPersonId()))
                .filter(c -> c.getStatus() == ClaimStatus.OPEN || c.getStatus() == ClaimStatus.PENDING)
                .count();
        if (held >= max) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "The person already has " + max + " open claims, the sheet's maximum");
        }
    }

    /**
     * Refuse opening the claim when the period it belongs to (the one its due-by falls in) caps its
     * person's claims and the person already has that many OPEN or PENDING claims in it. The sheet is
     * locked (requireOpen), so two claims opened at once are counted one after the other.
     */
    private void requireUnderCap(String sheetId, Claim claim) {
        periods.containing(sheetId, claim.getDueBy()).filter(p -> p.getCap() != null).ifPresent(p -> {
            long held = claims.findBySheetIdOrderByListSeqDesc(sheetId).stream()
                    .filter(c -> !c.getId().equals(claim.getId()) && c.getPersonId().equals(claim.getPersonId()))
                    .filter(c -> c.getStatus() == ClaimStatus.OPEN || c.getStatus() == ClaimStatus.PENDING)
                    .filter(c -> p.contains(c.getDueBy()))
                    .count();
            if (held >= p.getCap()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "The person already has " + p.getCap()
                        + " open claims in the period " + p.getName());
            }
        });
    }

    /**
     * Delete a DRAFT claim: it becomes DELETED, counts nowhere and can no longer be edited, opened or
     * voided; its log gains a DELETED line and CLAIM_DELETED is written. Refused for any other status
     * and for a claim in a closed period.
     */
    @Transactional
    public Claim delete(String sheetId, Long id, String user) {
        Claim claim = claims.lockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
        return rollup.tracking(sheetId, user, () -> {
            periods.requireOpen(sheetId, claim.getDueBy());
            if (claim.getStatus() != ClaimStatus.DRAFT) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "A " + claim.getStatus() + " claim cannot be deleted");
            }
            requireNotLockedByOther(claim, user);
            Person person = person(sheetId, claim);
            claim.setStatus(ClaimStatus.DELETED);
            claim.setLockedBy(null);
            Claim saved = claims.save(claim);
            log(sheetId, user, person, saved);
            audit("CLAIM_DELETED", sheetId, user, person, saved);
            return saved;
        });
    }

    /**
     * Restore a DELETED claim to DRAFT, on the same sheet-today it was deleted (its log's last DELETED
     * line); its log gains a DRAFT line and CLAIM_RESTORED is written. Refused for any other status, on a
     * later day, and for a claim in a closed period.
     */
    @Transactional
    public Claim restore(String sheetId, Long id, String user) {
        Claim claim = claims.lockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
        return rollup.tracking(sheetId, user, () -> {
            periods.requireOpen(sheetId, claim.getDueBy());
            if (claim.getStatus() != ClaimStatus.DELETED) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "A " + claim.getStatus() + " claim cannot be restored");
            }
            LocalDate deletedOn = logs.findBySheetIdAndClaimIdOrderByIdAsc(sheetId, claim.getId()).stream()
                    .filter(l -> l.getStatus() == ClaimStatus.DELETED)
                    .map(ClaimLog::getDate)
                    .reduce((a, b) -> b)
                    .orElse(null);
            if (deletedOn == null || !deletedOn.equals(sheets.today(sheetId))) {
                throw new ResponseStatusException(HttpStatus.GONE,
                        "A deleted claim can be restored only on the day it was deleted");
            }
            if (claim.getCorrects() != null) {
                requireWithinRemaining(sheetId, claim.getPersonId(), claim.getAmount(), claim.getCorrects(), claim.getId());
            }
            Person person = person(sheetId, claim);
            claim.setStatus(ClaimStatus.DRAFT);
            Claim saved = claims.save(claim);
            log(sheetId, user, person, saved);
            audit("CLAIM_RESTORED", sheetId, user, person, saved);
            return saved;
        });
    }

    /**
     * Settle a claim as part of a bulk settle, by exactly the rules of settling one (PENDING counts),
     * and mark it with the batch: {@code batch}, or, when null (the first claim the bulk settle
     * settles), the sheet's next batch number. In one transaction, so a refused settle gives no number out.
     */
    @Transactional
    public Claim settleInBatch(String sheetId, Long id, String user, Long batch) {
        Claim saved = changeStatus(sheetId, id, ClaimStatus.SETTLED, user);
        saved.setSettleBatch(batch != null ? batch : sheets.nextSettleBatch(sheetId));
        return claims.save(saved);
    }

    /** How many days after its settlement (the status log's last SETTLED date) a steward may still void a claim. */
    private static final int VOID_SETTLED_DAYS = 7;

    /**
     * A steward voids a SETTLED claim within {@link #VOID_SETTLED_DAYS} days of its settlement by the
     * sheet's today: its frozen figure leaves every total, and it keeps its number. Refused for anyone
     * who is not a steward and on a later day (the caller has already refused a claim in a closed period).
     */
    private Claim voidSettled(String sheetId, Claim claim, String user, String voidReason) {
        access.requireEditor(sheetId, user);
        access.requireSteward(sheetId, user, "Only a steward can void a settled claim");
        LocalDate today = sheets.today(sheetId);
        LocalDate settledOn = logs.findBySheetIdAndClaimIdOrderByIdAsc(sheetId, claim.getId()).stream()
                .filter(l -> l.getStatus() == ClaimStatus.SETTLED)
                .map(ClaimLog::getDate)
                .reduce((a, b) -> b)
                .orElse(null);
        if (settledOn == null || today.isAfter(settledOn.plusDays(VOID_SETTLED_DAYS))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "A settled claim can be voided only within " + VOID_SETTLED_DAYS + " days of its settlement");
        }
        String reason = voidReasons.requireValid(sheetId, voidReason);
        Person person = person(sheetId, claim);
        BigDecimal reversed = claim.getSettledDue();
        claim.setStatus(ClaimStatus.VOID);
        claim.setVoidReason(reason);
        Claim saved = claims.save(claim);
        log(sheetId, user, person, saved);
        audit("CLAIM_VOIDED", sheetId, user, person, saved, saved.getNumber(),
                "reversed=" + figure(reversed) + (reason == null ? "" : " reason=" + reason));
        return saved;
    }

    /**
     * A steward approves a PENDING claim: it becomes SETTLED, its due fixed now as it shows it (its bound
     * or live figure with any late charge). Refused for any other claim, for a user who is not a steward, and
     * for the user who opened the claim.
     */
    @Transactional
    public Claim approve(String sheetId, Long id, String user) {
        Claim claim = claims.lockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
        return rollup.tracking(sheetId, user, () -> {
            periods.requireOpen(sheetId, claim.getDueBy());
            requirePending(claim, "approved");
            Person person = person(sheetId, claim);
            if (!person.approvedBy(user)) {
                access.requireSteward(sheetId, user);
            }
            if (user.strip().equals(claim.getOpenedBy())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "The user who opened a claim cannot approve it");
            }
            if (user.strip().equals(claim.getEditedBy())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "The user who last edited a claim cannot approve it");
            }
            BigDecimal due = rollup.due(sheetId, person, claim);
            requireProof(sheetId, claim, due, "approved");
            return settle(sheetId, user, person, claim, due, "CLAIM_APPROVED");
        });
    }

    /**
     * A steward reviews a REVIEW claim: it becomes OPEN, still unnumbered (it is numbered when settled); who opened it stays as it
     * was. Refused for any other claim and for a user who is not a steward.
     */
    @Transactional
    public Claim review(String sheetId, Long id, String user) {
        Claim claim = claims.lockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
        return rollup.tracking(sheetId, user, () -> {
            periods.requireOpen(sheetId, claim.getDueBy());
            if (claim.getStatus() != ClaimStatus.REVIEW) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "A " + claim.getStatus() + " claim cannot be reviewed");
            }
            access.requireSteward(sheetId, user, "Only a steward can review a claim");
            Person person = person(sheetId, claim);
            claim.setStatus(ClaimStatus.OPEN);
            Claim saved = claims.save(claim);
            log(sheetId, user, person, saved);
            audit("CLAIM_REVIEWED", sheetId, user, person, saved, null, null);
            audit("CLAIM_OPENED", sheetId, user, person, saved, saved.getNumber(), null);
            return saved;
        });
    }

    /**
     * A steward rejects a PENDING claim, with a reason: it goes back to OPEN, still bound by its person's
     * last statement if that statement included it. Refused for any other claim, a blank reason, and a
     * user who is not a steward.
     */
    @Transactional
    public Claim reject(String sheetId, Long id, String reason, String user) {
        Claim claim = claims.lockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
        return rollup.tracking(sheetId, user, () -> {
            periods.requireOpen(sheetId, claim.getDueBy());
            requirePending(claim, "rejected");
            if (reason == null || reason.isBlank()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A rejection needs a reason");
            }
            Person person = person(sheetId, claim);
            if (!person.approvedBy(user)) {
                access.requireSteward(sheetId, user);
            }
            claim.setStatus(ClaimStatus.OPEN);
            claim.setSettleBatch(null);
            Claim saved = claims.save(claim);
            log(sheetId, user, person, saved);
            audit("CLAIM_REJECTED", sheetId, user, person, saved, saved.getNumber(), "reason=" + reason.strip());
            return saved;
        });
    }

    /**
     * A steward re-settles a SETTLED claim: its due is frozen again at the figure it would have today as
     * an OPEN claim bound by no statement (today's rates, grades, floor and late charge). Its status log
     * gains a SETTLED line. Refused for any other claim, a user who is not a steward, and a claim in a
     * closed period.
     */
    @Transactional
    public Claim resettle(String sheetId, Long id, String user) {
        Claim claim = claims.lockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
        return rollup.tracking(sheetId, user, () -> {
            periods.requireOpen(sheetId, claim.getDueBy());
            if (claim.getStatus() != ClaimStatus.SETTLED) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "A " + claim.getStatus() + " claim cannot be re-settled");
            }
            if (!access.isSteward(sheetId, user)) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only a steward can re-settle a claim");
            }
            Person person = person(sheetId, claim);
            BigDecimal old = claim.getSettledDue();
            BigDecimal now = rollup.openDue(sheetId, person, claim);
            claim.setSettledDue(now);
            Claim saved = claims.save(claim);
            log(sheetId, user, person, saved);
            audit("CLAIM_RESETTLED", sheetId, user, person, saved, saved.getNumber(),
                    "old=" + figure(old) + " new=" + figure(now));
            watchers.notifyWatchers(sheetId, user, person, saved.getNumber());
            return saved;
        });
    }

    /**
     * Defer an OPEN claim until a date after the sheet's today: until the sheet's today reaches it, the
     * claim counts in no total, is not overdue, cannot be settled and is left unbound by a statement. A claim a
     * statement binds is not deferred while bound (it counts, can be overdue and be settled): the deferral takes
     * effect only once the binding ends — the statement is cancelled, or the next statement leaves it unbound.
     * Refused for a claim that is not OPEN, a date not after today, and a claim in a closed period.
     */
    @Transactional
    public Claim defer(String sheetId, Long id, LocalDate until, String user) {
        Claim claim = claims.lockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
        return rollup.tracking(sheetId, user, () -> {
            periods.requireOpen(sheetId, claim.getDueBy());
            if (claim.getStatus() != ClaimStatus.OPEN) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "A " + claim.getStatus() + " claim cannot be deferred");
            }
            LocalDate today = sheets.today(sheetId);
            if (until == null || !until.isAfter(today)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "A claim is deferred to a date after today");
            }
            Person person = person(sheetId, claim);
            claim.setDeferredUntil(until);
            Claim saved = claims.save(claim);
            audit("CLAIM_DEFERRED", sheetId, user, person, saved, saved.getNumber(), "until=" + until);
            return saved;
        });
    }

    /**
     * A steward waives an OPEN or PENDING claim's late charge: from then on it bears none, whatever its
     * overdue state. Refused for a user who is not a steward, a claim of any other status, and a claim
     * already waived.
     */
    @Transactional
    public Claim waive(String sheetId, Long id, String user) {
        Claim claim = claims.lockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
        return rollup.tracking(sheetId, user, () -> {
            if (!access.isSteward(sheetId, user)) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only a steward can waive a late charge");
            }
            if (claim.getStatus() != ClaimStatus.OPEN && claim.getStatus() != ClaimStatus.PENDING) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "A " + claim.getStatus() + " claim's late charge cannot be waived");
            }
            if (claim.isWaived()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "The claim's late charge is already waived");
            }
            Person person = person(sheetId, claim);
            claim.setWaived(true);
            Claim saved = claims.save(claim);
            audit("CLAIM_WAIVED", sheetId, user, person, saved);
            return saved;
        });
    }

    /**
     * A steward assigns a REVIEW claim to a user, who is shown on the claim. Refused for a blank user,
     * a claim of any other status, and a user who is not a steward.
     */
    @Transactional
    public Claim assignReview(String sheetId, Long id, String assignee, String user) {
        Claim claim = claims.lockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
        access.requireSteward(sheetId, user, "Only a steward can assign a review");
        if (claim.getStatus() != ClaimStatus.REVIEW) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "A " + claim.getStatus() + " claim's review cannot be assigned");
        }
        if (assignee == null || assignee.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Name the user to assign the review to");
        }
        String to = assignee.strip();
        Person person = person(sheetId, claim);
        claim.setReviewAssigned(to);
        Claim saved = claims.save(claim);
        audit("REVIEW_ASSIGNED", sheetId, user, person, saved, saved.getNumber(), "user=" + to);
        return saved;
    }

    /**
     * Hold an OPEN or PENDING claim, or release it when it is held: a hold leaves the claim in every
     * total. Refused for a claim
     * of any other status.
     */
    @Transactional
    public Claim toggleHold(String sheetId, Long id, String user) {
        Claim claim = claims.lockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
        return rollup.tracking(sheetId, user, () -> {
            if (claim.getStatus() != ClaimStatus.OPEN && claim.getStatus() != ClaimStatus.PENDING) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "A " + claim.getStatus() + " claim cannot be held or released");
            }
            Person person = person(sheetId, claim);
            boolean hold = !claim.isHeld();
            claim.setHeld(hold);
            Claim saved = claims.save(claim);
            audit(hold ? "CLAIM_HELD" : "CLAIM_RELEASED", sheetId, user, person, saved);
            return saved;
        });
    }

    /**
     * Split an amount off an OPEN claim. The claim keeps the rest of its amount and loses any figure a
     * statement bound it to; a new OPEN claim with the split-off amount, the same date and note, the next
     * number, opened by the user, its due-by fixed now from the terms in force on the date and naming the
     * original's number as split-from, is listed as its person's newest claim. Refused for an amount not
     * more than 0.00 and less than the claim's, a claim that is not OPEN (PENDING, deferred, settled...),
     * a claim in a closed period, and a user whose role may not open a claim.
     */
    @Transactional
    public Claim split(String sheetId, Long id, BigDecimal amount, String user) {
        Claim claim = claims.lockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
        return rollup.tracking(sheetId, user, () -> {
            periods.requireOpen(sheetId, claim.getDueBy());
            LocalDate today = sheets.today(sheetId);
            if (claim.getStatus() != ClaimStatus.OPEN || claim.isDeferredOn(today)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Only an OPEN claim that is not deferred can be split");
            }
            if (amount.signum() <= 0 || amount.compareTo(claim.getAmount()) >= 0) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "The amount split off must be more than 0.00 and less than the claim's");
            }
            // The new claim is opened by the user who splits.
            access.require(sheetId, user, "open");
            Person person = person(sheetId, claim);
            claim.setAmount(claim.getAmount().subtract(amount));
            claim.bind(false, null);
            Claim original = claims.save(claim);

            Claim part = new Claim(sheetId, claim.getPersonId(), amount, claim.getDate(), claim.getNote());
            // The part is created now: its terms are those in force on the sheet's today.
            int partTerms = termsFor(sheetId, person, today);
            part.setTerms(partTerms);
            part.setDueBy(holidays.businessDaysAfter(sheetId, claim.getDate(), partTerms));
            // The part belongs to the period its own due-by falls in: numbered in it, and a late entry while it is soft-closed.
            part.setLateEntry(periods.containing(sheetId, part.getDueBy()).filter(p -> p.isSoftClosed()).isPresent());
            part.setListSeq(claims.nextListSeq());
            // A part split off keeps the rates of the claim it was split from.
            part.setAddedSeq(original.getAddedSeq());
            part.setStatus(ClaimStatus.OPEN);
            // The part is OPEN, so it has no number until it is settled.
            part.setOpenedBy(user.strip());
            part.setSplitFrom(original.getNumber());
            // A claim split off another carries the original's tags.
            part.setTags(original.getTags());
            Claim saved = claims.save(part);
            log(sheetId, user, person, saved);
            audit("CLAIM_SPLIT", sheetId, user, person, original, original.getNumber(), "into=" + (saved.getNumber() == null ? "" : saved.getNumber()));
            audit("CLAIM_OPENED", sheetId, user, person, saved, saved.getNumber(), null);
            return saved;
        });
    }

    /**
     * Part-settle an OPEN claim: the amount is split off exactly as {@link #split} does, and the new claim
     * is settled at once by the user exactly as a settle does (PENDING when the clerk limit says so). The
     * four-eyes rules and the proof rule are judged on the original claim as it stands before the split
     * (the new claim's opener is the user, who may still settle it). Any refusal refuses the whole action:
     * one transaction, so nothing is stored and nothing audited.
     */
    @Transactional
    public Claim settlePart(String sheetId, Long id, BigDecimal amount, String user) {
        Claim original = claims.lockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
        periods.requireOpen(sheetId, original.getDueBy());
        access.require(sheetId, user, "settle");
        if (user.strip().equals(original.getOpenedBy())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The user who opened a claim cannot settle it");
        }
        if (user.strip().equals(original.getEditedBy())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The user who last edited a claim cannot settle it");
        }
        if (original.getStatus() == ClaimStatus.OPEN) {
            requireProof(sheetId, original, rollup.due(sheetId, person(sheetId, original), original), "settled");
        }
        Claim part = split(sheetId, id, amount, user);
        return rollup.tracking(sheetId, user, () -> {
            Person person = person(sheetId, part);
            part.setSettleBatch(null);
            BigDecimal due = rollup.due(sheetId, person, part);
            if (!access.maySettle(sheetId, user, person.gradeOn(sheets.today(sheetId)), part.getDate(), due)) {
                part.setStatus(ClaimStatus.PENDING);
                part.setPendingOn(sheets.today(sheetId));
                Claim saved = claims.save(part);
                log(sheetId, user, person, saved);
                audit("CLAIM_PENDING", sheetId, user, person, saved);
                return saved;
            }
            return settle(sheetId, user, person, part, due, "CLAIM_SETTLED");
        });
    }

    /**
     * A steward re-dates an OPEN or PENDING claim. Its due-by stays as it was fixed and a figure bound by
     * a statement stays bound; its period follows the new date. When per-period numbering is on and the
     * period changes, the claim takes the next number of its new period's series, and its old number is
     * retired, never given out again. Refused for any other claim, a user who is not a steward, a date
     * after its person retired, and a claim in a closed period or a new date inside one.
     */
    @Transactional
    public Claim redate(String sheetId, Long id, LocalDate date, String user) {
        Claim claim = claims.lockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
        return rollup.tracking(sheetId, user, () -> {
            if (date == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A claim is re-dated to a date");
            }
            access.requireSteward(sheetId, user, "Only a steward can re-date a claim");
            if (!claim.getStatus().isOpen()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "A " + claim.getStatus() + " claim cannot be re-dated");
            }
            LocalDate old = claim.getDate();
            // Its period follows its due-by, which a re-date leaves as it was fixed: its period and number stay.
            periods.requireOpen(sheetId, claim.getDueBy());
            Person person = person(sheetId, claim);
            requireNotRetired(person, date);
            claim.setDate(date);
            Claim saved = claims.save(claim);
            audit("CLAIM_REDATED", sheetId, user, person, saved, saved.getNumber(),
                    "old=" + old + " new=" + date);
            return saved;
        });
    }

    /**
     * A steward sets a DRAFT, OPEN or PENDING claim's due-by directly. A due-by set so stays as set: a
     * holiday added later does not move it; overdue, the late charge, grace and the claim's period follow
     * it. Refused for a missing date, a user who is not a steward, a claim of any other status, and a claim
     * in a closed period or a new due-by inside one.
     */
    @Transactional
    public Claim setDueBy(String sheetId, Long id, LocalDate date, String user) {
        Claim claim = claims.lockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
        return rollup.tracking(sheetId, user, () -> {
            if (date == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A claim's due-by is set to a date");
            }
            access.requireSteward(sheetId, user, "Only a steward can set a claim's due-by");
            if (claim.getStatus() != ClaimStatus.DRAFT && !claim.getStatus().isOpen()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "A " + claim.getStatus() + " claim's due-by cannot be set");
            }
            periods.requireOpen(sheetId, claim.getDueBy());
            periods.requireOpen(sheetId, date);
            LocalDate old = claim.getDueBy();
            Person person = person(sheetId, claim);
            claim.setDueBy(date);
            claim.setDueBySet(true);
            Claim saved = claims.save(claim);
            audit("CLAIM_DUE_BY_SET", sheetId, user, person, saved, saved.getNumber(),
                    "old=" + old + " new=" + date);
            return saved;
        });
    }

    /**
     * Remind an OPEN or PENDING claim: REMIND is written and the claim's reminded date becomes the
     * sheet's today. Refused for a claim in any other status, and for a second reminder on the same
     * sheet-today. When the sheet has an escalation gap and the claim's previous reminder was at least
     * that many days before the sheet's today, ESCALATE follows the REMIND line, once per claim ever.
     */
    @Transactional
    public Claim remind(String sheetId, Long id, String user) {
        Claim claim = claims.lockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
        if (!claim.getStatus().isOpen()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "A " + claim.getStatus() + " claim cannot be reminded");
        }
        LocalDate today = sheets.today(sheetId);
        if (today.equals(claim.getRemindedOn())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The claim was already reminded today");
        }
        Person person = person(sheetId, claim);
        LocalDate previous = claim.getRemindedOn();
        Integer gap = sheets.get(sheetId).getEscalateAfter();
        boolean escalate = gap != null && previous != null && !claim.isEscalated()
                && !previous.plusDays(gap).isAfter(today);
        claim.setRemindedOn(today);
        if (escalate) {
            claim.setEscalated(true);
        }
        Claim saved = claims.save(claim);
        audit("REMIND", sheetId, user, person, saved);
        if (escalate) {
            audit("ESCALATE", sheetId, user, person, saved);
        }
        return saved;
    }

    /**
     * Raise a claim's proofs count by one. Refused for a SETTLED or VOID claim, and for a claim in a
     * closed period (which would refuse an edit of it).
     */
    @Transactional
    public Claim addProof(String sheetId, Long id, String user) {
        return addProof(sheetId, id, null, user);
    }

    /**
     * As above, the proof of the kind given (receipt or photo; null: none chosen, a receipt). The audit
     * line carries the kind at its end only when one was chosen.
     */
    @Transactional
    public Claim addProof(String sheetId, Long id, String kind, String user) {
        Claim claim = claims.lockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
        return rollup.tracking(sheetId, user, () -> {
            periods.requireOpen(sheetId, claim.getDueBy());
            if (claim.getStatus() == ClaimStatus.SETTLED || claim.getStatus() == ClaimStatus.VOID
                    || claim.getStatus() == ClaimStatus.DELETED) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "A " + claim.getStatus() + " claim cannot take a proof");
            }
            Person person = person(sheetId, claim);
            claim.addProof(kind == null ? "receipt" : kind);
            Claim saved = claims.save(claim);
            audit("CLAIM_PROOF_ADDED", sheetId, user, person, saved, saved.getNumber(), "proofs=" + saved.getProofs()
                    + (kind == null ? "" : " kind=" + kind));
            return saved;
        });
    }

    /**
     * Refuses settling or approving a claim with no proofs whose due is above the proof threshold in force
     * on the claim's date: that of its person's grade on that date when one is set, else the sheet's.
     */
    private void requireProof(String sheetId, Claim claim, BigDecimal due, String verb) {
        net.officefloor.hq.app.sheet.Sheet sheet = sheets.get(sheetId);
        if (!sheet.needsProof(person(sheetId, claim).gradeOn(claim.getDate()), claim.getDate(), due)) {
            return;
        }
        if (claim.getProofs() == 0) {
            throw new ResponseStatusException(HttpStatus.PRECONDITION_REQUIRED,
                    "A claim whose due is above the proof threshold cannot be " + verb + " without a proof");
        }
        for (String kind : sheet.proofKindList()) {
            if (claim.getProofsOf(kind) == 0) {
                throw new ResponseStatusException(HttpStatus.PRECONDITION_REQUIRED,
                        "A claim whose due is above the proof threshold cannot be " + verb + " without a " + kind + " proof");
            }
        }
    }

    private static String figure(BigDecimal due) {
        return due == null ? "n/a" : due.setScale(2).toPlainString();
    }

    /**
     * A steward moves a DRAFT, OPEN or PENDING claim to another person on the sheet. It takes the next
     * number of the sequence it is numbered in (a draft, having none, gets none), its old number retired
     * and never given out again; it keeps its date, loses any figure a statement bound it to (it is live until its new person's next
     * statement), and is listed as its new person's newest claim. Refused for a SETTLED or VOID claim, a
     * user whose role may not reassign (the permission matrix), the claim's own person, a person retired before its date, a claim in a
     * closed period, and an opened correction (which names a settled claim of its own person; a DRAFT one may move).
     */
    @Transactional
    public Claim reassign(String sheetId, Long id, Long toPersonId, String user) {
        return reassign(sheetId, id, toPersonId, user, false);
    }

    /**
     * Reassign as {@link #reassign(String, Long, Long, String)}; a bulk move ({@code bulk}) also takes a
     * claim already the person's, re-listing it as their newest, rather than refusing it.
     */
    @Transactional
    public Claim reassign(String sheetId, Long id, Long toPersonId, String user, boolean bulk) {
        Claim claim = claims.lockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
        return rollup.tracking(sheetId, user, () -> {
            periods.requireOpen(sheetId, claim.getDueBy());
            if (claim.getStatus() != ClaimStatus.DRAFT && !claim.getStatus().isOpen()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "A " + claim.getStatus() + " claim cannot be reassigned");
            }
            access.require(sheetId, user, "reassign");
            Person from = person(sheetId, claim);
            Person to = people.findByIdAndSheetId(toPersonId, sheetId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
            if (!bulk && to.getId().equals(from.getId())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "The claim is already " + to.getName() + "'s");
            }
            requireNotRetired(to, claim.getDate());
            if (claim.getStatus() != ClaimStatus.DRAFT) {
                // A draft correction may move while it is still being prepared; an opened one stays with
                // the person whose claim it corrects.
                requireCorrects(sheetId, to.getId(), claim.getAmount(), claim.getCorrects(), claim.getId());
            }
            claim.moveTo(to.getId(), claims.nextListSeq());
            if (!bulk) {
                // A person holds no share of their own claim: one the claim's new person held goes. A bulk
                // move leaves the claim's shares as they are.
                shares.deleteBySheetIdAndClaimIdAndPersonId(sheetId, claim.getId(), to.getId());
            }
            if (claim.getNumber() != null) {
                // A moved (or bulk re-listed) claim takes the next number of its sequence; its old number is retired, never given out again.
                if (claim.getNumberSeries() != null && claim.getNumberSeq() != null) {
                    claims.retireNumber(sheetId, claim.getNumberSeries(), claim.getNumberSeq());
                }
                assignNextNumber(sheetId, claim);
            }
            claim.bind(false, null);
            Claim saved = claims.save(claim);
            audit("CLAIM_REASSIGNED", sheetId, user, to, saved, saved.getNumber(),
                    "from=" + from.getName() + " to=" + to.getName());
            return saved;
        });
    }

    /**
     * Give the claim the next number of the sequence it is numbered in: when per-period numbering is on,
     * its period's (the one its due-by falls in; X in none), counting from 1 in each; else the sheet tree's
     * within the fiscal year its due-by falls in, {@code <FY>-<n>}, counting from 1 in each fiscal year.
     */
    public void assignNextNumber(String sheetId, Claim claim) {
        var sheet = sheets.get(sheetId);
        if (sheet.numbersByPeriod()) {
            String series = periods.containing(sheetId, claim.getDueBy()).map(p -> p.getName()).orElse("X");
            claim.setSeriesNumber(series, claims.lastSeq(sheetId, series) + 1);
        } else {
            String fy = sheet.fiscalYearOf(claim.getDueBy() != null ? claim.getDueBy() : claim.getDate());
            claim.setNumber(fy + "-" + sheets.nextFiscalClaimNumber(sheetId, fy));
        }
    }

    /** Settle the claim with this due fixed in, and audit it as {@code event} with the due at the end. */
    private Claim settle(String sheetId, String user, Person person, Claim claim, BigDecimal due, String event) {
        return settle(sheetId, user, person, claim, due, event, null);
    }

    /** As above, with a field (if any) at the end of the audit line. */
    private Claim settle(String sheetId, String user, Person person, Claim claim, BigDecimal due, String event,
            String extra) {
        if (claim.getNumber() == null) {
            // A claim is numbered when it is settled or approved: the next number of its sequence, placed by its
            // due-by as it stands now. The sheet is locked, so two claims settled at once take places in turn.
            assignNextNumber(sheetId, claim);
        }
        claim.setStatus(ClaimStatus.SETTLED);
        claim.setSettledDue(due);
        Claim saved = claims.save(claim);
        log(sheetId, user, person, saved);
        String settledDue = due == null ? "n/a" : due.toPlainString();
        audit(event, sheetId, user, person, saved, saved.getNumber(),
                "due=" + settledDue + (extra == null ? "" : " " + extra));
        watchers.notifyWatchers(sheetId, user, person, saved.getNumber());
        return saved;
    }

    /**
     * Write the claim's new status to its log: who gave it, the sheet's today, and the claim's due as
     * computed now that it has that status.
     */
    /**
     * The terms a claim created on {@code day} (the sheet's today then) is due by: the person's own in force on
     * that day, else those of the grade they had that day, else the sheet's in force on that day.
     */
    private int termsFor(String sheetId, Person person, LocalDate day) {
        Integer own = person.termsOn(day);
        return own != null ? own
                : sheets.get(sheetId).termsFor(person.gradeOn(day), day);
    }

    private void log(String sheetId, String user, Person person, Claim saved) {
        logs.save(new ClaimLog(sheetId, saved.getId(), saved.getStatus(), user.strip(), sheets.today(sheetId),
                rollup.due(sheetId, person, saved)));
    }

    /** The sheet's today. */
    @Transactional(readOnly = true)
    public LocalDate today(String sheetId) {
        return sheets.today(sheetId);
    }

    /** Every claim's status log on the sheet, oldest first, by claim id. */
    @Transactional(readOnly = true)
    public java.util.Map<Long, List<ClaimLog>> logs(String sheetId) {
        return logs.findBySheetIdOrderByIdAsc(sheetId).stream()
                .collect(java.util.stream.Collectors.groupingBy(ClaimLog::getClaimId));
    }

    /** One claim's status log, oldest first. */
    @Transactional(readOnly = true)
    public List<ClaimLog> log(String sheetId, Long claimId) {
        return logs.findBySheetIdAndClaimIdOrderByIdAsc(sheetId, claimId);
    }

    /** Every claim's comments on the sheet, oldest first, by claim id. */
    @Transactional(readOnly = true)
    public java.util.Map<Long, List<ClaimComment>> comments(String sheetId) {
        return comments.findBySheetIdOrderByIdAsc(sheetId).stream()
                .collect(java.util.stream.Collectors.groupingBy(ClaimComment::getClaimId));
    }

    /** One claim's comments, oldest first. */
    @Transactional(readOnly = true)
    public List<ClaimComment> comments(String sheetId, Long claimId) {
        return comments.findBySheetIdAndClaimIdOrderByIdAsc(sheetId, claimId);
    }

    /**
     * Comment a claim (in any status): the text, without surrounding spaces, is kept with the user and
     * the sheet's today. An empty comment is refused.
     */
    @Transactional
    public Claim comment(String sheetId, Long id, String text, String user) {
        Claim claim = claims.lockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
        String clean = text == null ? "" : text.strip();
        if (clean.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A comment cannot be empty");
        }
        Person person = person(sheetId, claim);
        comments.save(new ClaimComment(sheetId, claim.getId(), user.strip(), sheets.today(sheetId), clean));
        audit("COMMENT_ADDED", sheetId, user, person, claim, claim.getNumber(), "text=" + clean);
        return claim;
    }

    /** Every claim's shares on the sheet, in the order given, by claim id. */
    @Transactional(readOnly = true)
    public java.util.Map<Long, List<ClaimShare>> shares(String sheetId) {
        return shares.findBySheetIdOrderByIdAsc(sheetId).stream()
                .collect(java.util.stream.Collectors.groupingBy(ClaimShare::getClaimId));
    }

    /** One claim's shares, in the order given. */
    @Transactional(readOnly = true)
    public List<ClaimShare> shares(String sheetId, Long claimId) {
        return shares.findBySheetIdAndClaimIdOrderByIdAsc(sheetId, claimId);
    }

    /**
     * Share a claim with another person on the sheet: they hold the percent given (two decimals, more
     * than 0.00) of its due. Refused for the claim's own person, a person already holding a share of it,
     * shares that would total more than 100.00, and a SETTLED, VOID or DELETED claim.
     */
    @Transactional
    public Claim share(String sheetId, Long id, Long personId, BigDecimal share, String user) {
        Claim claim = claims.lockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
        Person holder = people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        return rollup.tracking(sheetId, user, () -> {
            ClaimStatus status = claim.getStatus();
            if (status == ClaimStatus.SETTLED || status == ClaimStatus.VOID || status == ClaimStatus.DELETED) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "A " + status + " claim cannot be shared");
            }
            if (share == null || share.signum() <= 0) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A share must be more than 0.00");
            }
            if (holder.getId().equals(claim.getPersonId())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "A claim cannot be shared with its own person");
            }
            List<ClaimShare> held = shares.findBySheetIdAndClaimIdOrderByIdAsc(sheetId, claim.getId());
            if (held.stream().anyMatch(s -> s.getPersonId().equals(holder.getId()))) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, holder.getName() + " already holds a share of the claim");
            }
            BigDecimal total = held.stream().map(ClaimShare::getShare).reduce(share, BigDecimal::add);
            if (total.compareTo(new BigDecimal("100.00")) > 0) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "The claim's shares cannot total more than 100.00");
            }
            Person person = person(sheetId, claim);
            shares.save(new ClaimShare(sheetId, claim.getId(), holder.getId(), share.setScale(2)));
            audit("CLAIM_SHARED", sheetId, user, person, claim, null,
                    "with=" + holder.getName() + " share=" + share.setScale(2).toPlainString());
            return claim;
        });
    }

    /** Every claim's lines on the sheet, in the order they were added, by claim id. */
    @Transactional(readOnly = true)
    public java.util.Map<Long, List<ClaimLine>> lines(String sheetId) {
        return lines.findBySheetIdOrderByIdAsc(sheetId).stream()
                .collect(java.util.stream.Collectors.groupingBy(ClaimLine::getClaimId));
    }

    /** One claim's lines, in the order they were added. */
    @Transactional(readOnly = true)
    public List<ClaimLine> lines(String sheetId, Long claimId) {
        return lines.findBySheetIdAndClaimIdOrderByIdAsc(sheetId, claimId);
    }

    /** The quantities times the unit amounts of the lines, added up. */
    static BigDecimal linesTotal(List<ClaimLine> own) {
        return own.stream().map(ClaimLine::total).reduce(BigDecimal.ZERO.setScale(2), BigDecimal::add);
    }

    /**
     * Add a line to a DRAFT claim: a label (without surrounding spaces, not empty), a quantity of at least
     * 1 and a unit amount of two decimals. The claim's amount becomes its lines' total. Adding a line
     * counts as editing the claim, under the same rules: refused for a claim that is not a DRAFT, one due
     * inside a closed period and one another user's editor locks.
     */
    @Transactional
    public Claim addLine(String sheetId, Long id, String label, int qty, BigDecimal unit, String user) {
        return rollup.tracking(sheetId, user, () -> {
            // The sheet is locked first (requireOpen), as an editor's lock takes it.
            periods.requireOpen(sheetId);
            Claim claim = claims.lockByIdAndSheetId(id, sheetId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
            if (claim.getStatus() != ClaimStatus.DRAFT) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "A " + claim.getStatus() + " claim cannot be edited");
            }
            requireNotLockedByOther(claim, user);
            periods.requireOpen(sheetId, claim.getDueBy());
            String clean = label == null ? "" : label.strip();
            if (clean.isEmpty()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A line needs a label");
            }
            if (qty < 1) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A line's quantity is at least 1");
            }
            if (unit == null || unit.signum() < 0 || unit.stripTrailingZeros().scale() > 2) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A line's unit amount has two decimals");
            }
            ClaimLine line = lines.save(new ClaimLine(sheetId, claim.getId(), clean, qty, unit.setScale(2)));
            claim.setAmount(linesTotal(lines.findBySheetIdAndClaimIdOrderByIdAsc(sheetId, claim.getId())));
            // Four eyes: whoever last edited a claim cannot also settle or approve it.
            claim.setEditedBy(user.strip());
            Claim saved = claims.save(claim);
            audit("CLAIM_LINE_ADDED", sheetId, user, person(sheetId, saved), saved, saved.getNumber(),
                    "label=" + line.getLabel() + " qty=" + line.getQty() + " unit=" + line.getUnit().toPlainString());
            return saved;
        });
    }

    private static void requirePending(Claim claim, String verb) {
        if (claim.getStatus() != ClaimStatus.PENDING) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "A " + claim.getStatus() + " claim cannot be " + verb);
        }
    }

    private Person person(String sheetId, Claim claim) {
        return people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
    }

    /**
     * The date that decides how a claim's live figures round against the sheet's policy date: its own
     * date, or for a correction the date of the claim (of the same person) it corrects.
     */
    @Transactional(readOnly = true)
    public LocalDate roundingDate(String sheetId, Claim c) {
        if (c.getCorrects() == null) {
            return c.getDate();
        }
        return roundingDate(c, claims.findBySheetIdAndPersonId(sheetId, c.getPersonId()));
    }

    /** As above, finding the corrected claim among {@code others}. */
    public static LocalDate roundingDate(Claim c, List<Claim> others) {
        if (c.getCorrects() == null) {
            return c.getDate();
        }
        return others.stream()
                .filter(o -> o.getPersonId().equals(c.getPersonId()) && c.getCorrects().equals(o.getNumber()))
                .map(Claim::getDate)
                .findFirst().orElse(c.getDate());
    }

    /** Records the change; it is written to the audit file only if the transaction commits. */
    private void audit(String event, String sheetId, String user, Person person, Claim c) {
        audit(event, sheetId, user, person, c, c.getNumber(), null);
    }

    /** As above, with the claim's number (if it has one), then the field given (if any), at the end of the line. */
    private void audit(String event, String sheetId, String user, Person person, Claim c, String number,
            String last) {
        List<String> fields = new java.util.ArrayList<>(List.of(
                "person=" + person.getName(),
                "amount=" + c.getAmount().setScale(2).toPlainString(),
                "date=" + c.getDate()));
        if (number != null) {
            fields.add("number=" + number);
        }
        if (last != null) {
            fields.add(last);
        }
        events.publishEvent(new AuditEvent(event, sheetId, user.strip(), fields.toArray(String[]::new)));
    }

    /**
     * Tags as a claim keeps them: each of the comma separated tags trimmed and lower-cased, blanks and
     * repeats dropped, sorted and joined by commas; null when none is left.
     */
    public static String cleanTags(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        java.util.SortedSet<String> set = new java.util.TreeSet<>();
        for (String t : text.split(",")) {
            String tag = t.strip().toLowerCase(java.util.Locale.ROOT);
            if (!tag.isEmpty()) {
                set.add(tag);
            }
        }
        return set.isEmpty() ? null : String.join(",", set);
    }

    /** Keeps each of the tags (as a claim keeps them; null: none) among the tags ever used on the sheet. */
    public void recordTags(String sheetId, String claimTags) {
        if (claimTags == null) {
            return;
        }
        for (String tag : claimTags.split(",")) {
            if (!tags.existsBySheetIdAndName(sheetId, tag)) {
                tags.save(new SheetTag(sheetId, tag));
            }
        }
    }

    /** Every tag ever used on the sheet, by name. */
    @Transactional(readOnly = true)
    public List<String> tags(String sheetId) {
        return tags.findBySheetIdOrderByNameAsc(sheetId).stream().map(SheetTag::getName).toList();
    }

    /** An external reference without surrounding spaces; null when blank (no reference). */
    public static String cleanRef(String ref) {
        if (ref == null || ref.isBlank()) {
            return null;
        }
        return ref.strip();
    }

    /** Refuses a reference already carried by a claim on the sheet (other than {@code self}), compared without regard to case. */
    public void requireRefUnused(String sheetId, String ref, Long self) {
        if (ref == null) {
            return;
        }
        boolean used = self == null ? claims.existsBySheetIdAndRefIgnoreCase(sheetId, ref)
                : claims.existsBySheetIdAndRefIgnoreCaseAndIdNot(sheetId, ref, self);
        if (used) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The reference " + ref + " is already used on the sheet");
        }
    }

    private static String clean(String note) {
        return note == null ? "" : note.strip();
    }

    /**
     * Refuses a correction (a negative amount) that does not name, by number, a SETTLED claim of the
     * same person, a correction larger than what remains of the claim it corrects, and a claim that is
     * not a correction but names one. {@code self} is the claim being checked, if already stored: it is
     * left out of the corrections already made.
     */
    private void requireCorrects(String sheetId, Long personId, BigDecimal amount, String corrects, Long self) {
        if (amount.signum() >= 0) {
            if (corrects != null) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Only a negative amount corrects a claim");
            }
            return;
        }
        if (corrects == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A negative amount must name the claim it corrects");
        }
        boolean settled = claims.findBySheetIdAndPersonId(sheetId, personId).stream()
                .anyMatch(c -> corrects.equals(c.getNumber()) && c.getStatus() == ClaimStatus.SETTLED);
        if (!settled) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "A correction must name a settled claim of the same person");
        }
        requireWithinRemaining(sheetId, personId, amount, corrects, self);
    }

    /**
     * Refuses a correction larger than what remains of the claim it corrects: the target's amount less
     * the amounts of the corrections already made against it (VOID and DELETED ones left out, and
     * {@code self}, the correction being checked).
     */
    private void requireWithinRemaining(String sheetId, Long personId, BigDecimal amount, String corrects, Long self) {
        List<Claim> own = claims.findBySheetIdAndPersonId(sheetId, personId);
        BigDecimal remaining = own.stream()
                .filter(c -> corrects.equals(c.getNumber()) && c.getStatus() == ClaimStatus.SETTLED)
                .map(Claim::getAmount)
                .findFirst()
                .orElse(BigDecimal.ZERO);
        for (Claim c : own) {
            if (corrects.equals(c.getCorrects()) && c.getAmount().signum() < 0 && !c.getId().equals(self)
                    && c.getStatus() != ClaimStatus.VOID && c.getStatus() != ClaimStatus.DELETED) {
                remaining = remaining.add(c.getAmount());
            }
        }
        if (amount.negate().compareTo(remaining) > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "A correction cannot exceed what remains of the claim it corrects (" + remaining.max(BigDecimal.ZERO).setScale(2) + ")");
        }
    }

    /** Refuses a claim dated after its person's retirement date. */
    private static void requireNotRetired(Person person, LocalDate day) {
        if (person.retiredBefore(day)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A claim cannot be dated after its person retired");
        }
    }
}
