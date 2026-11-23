package net.officefloor.hq.app.claim;

import net.officefloor.hq.app.voidreason.VoidReasonService;

import net.officefloor.hq.app.access.Action;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.holiday.HolidayService;
import net.officefloor.hq.app.watch.WatchService;
import net.officefloor.hq.app.access.AccessService;
import net.officefloor.hq.app.person.PersonFlaggedException;
import net.officefloor.hq.app.due.DueService;
import net.officefloor.hq.app.period.Period;
import net.officefloor.hq.app.period.PeriodService;
import net.officefloor.hq.app.rate.RateService;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonNotFoundException;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ClaimService {

    /** Each person's claimed and the sheet's claimed-total. */
    public record Summary(Map<Long, BigDecimal> claimed, BigDecimal total) {
    }

    private final ClaimRepository claims;
    private final PersonRepository people;
    private final SheetService sheets;
    private final Audit audit;
    private final RateService rates;
    private final PeriodService periods;
    private final AccessService access;
    private final ClaimLogRepository log;
    private final WatchService watches;
    private final RetiredNumberRepository retired;
    private final HolidayService holidays;
    private final SheetTagRepository tagsUsed;
    private final VoidReasonService voidReasons;
    private final ClaimCommentRepository comments;
    private final ClaimLineRepository lines;

    public ClaimService(ClaimRepository claims, PersonRepository people, SheetService sheets, Audit audit,
            RateService rates, PeriodService periods, AccessService access, ClaimLogRepository log,
            WatchService watches, RetiredNumberRepository retired, HolidayService holidays,
            SheetTagRepository tagsUsed, VoidReasonService voidReasons, ClaimCommentRepository comments,
            ClaimLineRepository lines) {
        this.comments = comments;
        this.lines = lines;
        this.voidReasons = voidReasons;
        this.tagsUsed = tagsUsed;
        this.holidays = holidays;
        this.retired = retired;
        this.log = log;
        this.watches = watches;
        this.access = access;
        this.periods = periods;
        this.rates = rates;
        this.claims = claims;
        this.people = people;
        this.sheets = sheets;
        this.audit = audit;
    }

    /** The sheet's claims, newest first. */
    @Transactional(readOnly = true)
    public List<Claim> list(String sheet) {
        sheets.today(sheet); // refuses an unknown sheet
        return claims.listNewestFirst(sheet);
    }

    /** The sheet's today. */
    @Transactional(readOnly = true)
    public LocalDate today(String sheet) {
        return sheets.today(sheet);
    }

    /** The sheet's review SLA in days; null when none. */
    public Integer reviewSla(String sheet) {
        return sheets.reviewSla(sheet);
    }

    public Integer pendingSla(String sheet) {
        return sheets.pendingSla(sheet);
    }

    /** The sheet's policy versions, in the order made. */
    public net.officefloor.hq.app.sheet.PolicyVersions policyVersions(String sheet) {
        return sheets.policyVersions(sheet);
    }

    /** The sheet's claims' status logs by claim id, each oldest first. */
    @Transactional(readOnly = true)
    public Map<Long, List<ClaimLogEntry>> logs(String sheet) {
        return log.findBySheetIdOrderByIdAsc(sheet).stream()
                .collect(Collectors.groupingBy(ClaimLogEntry::getClaimId, LinkedHashMap::new, Collectors.toList()));
    }

    /** The claim's status log, oldest first. */
    @Transactional(readOnly = true)
    public List<ClaimLogEntry> log(Long claimId) {
        return log.findByClaimIdOrderByIdAsc(claimId);
    }

    /** The sheet's claims' comments by claim id, each oldest first. */
    @Transactional(readOnly = true)
    public Map<Long, List<ClaimComment>> comments(String sheet) {
        return comments.findBySheetIdOrderByIdAsc(sheet).stream()
                .collect(Collectors.groupingBy(ClaimComment::getClaimId, LinkedHashMap::new, Collectors.toList()));
    }

    /** The claim's comments, oldest first. */
    @Transactional(readOnly = true)
    public List<ClaimComment> comments(Long claimId) {
        return comments.findByClaimIdOrderByIdAsc(claimId);
    }

    /**
     * Adds a comment to the claim, by the user on the sheet's today, writing COMMENT_ADDED ending
     * text=<text>. An empty comment is refused.
     */
    @Transactional
    public Claim addComment(String sheet, String user, Long personId, Long id, String text) {
        Claim claim = requireClaim(sheet, personId, id);
        String t = text == null ? "" : text.strip();
        if (t.isEmpty()) {
            throw new ClaimCommentException("A comment cannot be empty");
        }
        Person person = requirePerson(sheet, personId);
        comments.saveAndFlush(new ClaimComment(sheet, claim.getId(), user.strip(), sheets.today(sheet), t));
        record("COMMENT_ADDED", sheet, user, person, claim, claim.getNumber(), " text=" + t);
        return claim;
    }

    /** The sheet's claims' lines by claim id, each in the order added. */
    @Transactional(readOnly = true)
    public Map<Long, List<ClaimLine>> lines(String sheet) {
        return lines.findBySheetIdOrderByIdAsc(sheet).stream()
                .collect(Collectors.groupingBy(ClaimLine::getClaimId, LinkedHashMap::new, Collectors.toList()));
    }

    /** The claim's lines, in the order added. */
    @Transactional(readOnly = true)
    public List<ClaimLine> lines(Long claimId) {
        return lines.findByClaimIdOrderByIdAsc(claimId);
    }

    /**
     * Adds a line to a DRAFT claim, which counts as editing it: the claim's amount becomes its lines'
     * quantities times unit amounts, added up, writing CLAIM_LINE_ADDED (with the new amount) ending
     * label=<label> qty=<qty> unit=<unit>. Refused for a line with no label, a quantity below 1 or a
     * unit amount of more than two decimals, and for a claim that is not a DRAFT, is due by a date in
     * a closed period, or whose editor another user holds open.
     */
    @Transactional
    public Claim addLine(String sheet, String user, Long personId, Long id, String label, Integer qty,
            BigDecimal unit) {
        Claim claim = requireClaim(sheet, personId, id);
        String l = label == null ? "" : label.strip();
        if (l.isEmpty()) {
            throw new ClaimLineException("A line needs a label");
        }
        if (qty == null || qty < 1) {
            throw new ClaimLineException("A line's quantity must be a whole number, at least 1");
        }
        if (unit == null || unit.stripTrailingZeros().scale() > 2) {
            throw new ClaimLineException("A line's unit amount must have at most two decimals");
        }
        if (claim.getStatus() != ClaimStatus.DRAFT) {
            throw new ClaimNotEditableException(id, claim.getStatus());
        }
        if (claim.isCorrection()) {
            throw new ClaimLineException("A correction takes no lines");
        }
        LocalDate today = sheets.today(sheet);
        String who = user.strip();
        if (claim.isLockedAgainst(who, today)) {
            throw new ClaimLockedException(id, claim.lockHolder(today));
        }
        periods.requireOpen(sheet, claim.getDueBy());
        Person person = requirePerson(sheet, personId);
        ClaimLine line = lines.saveAndFlush(new ClaimLine(sheet, claim.getId(), l, qty, unit));
        BigDecimal amount = lines.findByClaimIdOrderByIdAsc(claim.getId()).stream()
                .map(ClaimLine::total).reduce(BigDecimal.ZERO, BigDecimal::add);
        claim.update(amount, claim.getDate(), claim.getNote(), claim.getCorrects());
        claim.editedBy(who);
        claims.flush();
        record("CLAIM_LINE_ADDED", sheet, user, person, claim, claim.getNumber(),
                " label=" + l + " qty=" + qty + " unit=" + line.getUnit().toPlainString());
        return claim;
    }

    /**
     * Each person's claimed (sum of the amounts of their claims that are claimed, see {@link #claimedCounts},
     * leaving out corrections) and everyone's claimed added up. A hold does not take a claim out of claimed.
     */
    @Transactional(readOnly = true)
    public Summary summary(String sheet) {
        LocalDate today = sheets.today(sheet);
        Map<Long, Person> personOf = new HashMap<>();
        for (Person p : people.findBySheetIdOrderByPositionAscIdAsc(sheet)) {
            personOf.put(p.getId(), p);
        }
        Map<Long, BigDecimal> claimed = new LinkedHashMap<>();
        BigDecimal total = BigDecimal.ZERO.setScale(2);
        for (Claim c : claims.listNewestFirst(sheet)) {
            if (!c.isCorrection() && claimedCounts(c, personOf.get(c.getPersonId()), today)) {
                claimed.merge(c.getPersonId(), c.getAmount().setScale(2), BigDecimal::add);
                total = total.add(c.getAmount().setScale(2));
            }
        }
        return new Summary(claimed, total);
    }

    /**
     * Whether a claim's amount counts in claimed: OPEN, PENDING or SETTLED, except an OPEN or PENDING
     * claim not bound by a statement whose person's retirement date the sheet's today has reached, and
     * except a claim deferred on the sheet's today. A hold (the person's or the claim's) leaves it in.
     */
    public static boolean claimedCounts(Claim c, Person person, LocalDate today) {
        return c.getStatus().counts() && !c.isDeferredOn(today)
                && !(c.getStatus().isOpen() && !c.isBound() && person != null && person.isRetiredOn(today));
    }

    /**
     * Whether a claim counts in the live due totals: OPEN, PENDING or SETTLED, except an OPEN or PENDING
     * claim not bound by a statement whose person's retirement date the sheet's today has reached, and
     * except a claim deferred on the sheet's today. A hold (the person's or the claim's) leaves it in:
     * a hold only takes a person's cut out of the pools.
     */
    public static boolean counts(Claim c, Person person, LocalDate today) {
        return c.getStatus().counts() && !leftOutByRetirement(c, person, today) && !c.isDeferredOn(today);
    }

    /**
     * Whether its person's retirement reached on the sheet's today leaves the claim out of the live
     * totals (see {@link #counts}). A hold never does.
     */
    public static boolean leftOutByRetirement(Claim c, Person person, LocalDate today) {
        return c.getStatus().isOpen() && !c.isBound() && person != null && person.isRetiredOn(today);
    }

    /** Adds a claim to the person; a missing date takes the sheet's entry date when set, else its today. */
    @Transactional
    public Claim add(String sheet, String user, Long personId, BigDecimal amount, LocalDate date, String note,
            String corrects) {
        return add(sheet, user, personId, amount, date, note, corrects, null);
    }

    /** Adds a claim to the person carrying the external reference (blank for none), refused when the
     *  reference is already used on the sheet, compared without regard to case. */
    @Transactional
    public Claim add(String sheet, String user, Long personId, BigDecimal amount, LocalDate date, String note,
            String corrects, String ref) {
        return add(sheet, user, personId, amount, date, note, corrects, ref, null);
    }

    /** Adds a claim to the person carrying the external reference and the tags (comma separated;
     *  blank for none); CLAIM_ADDED ends tags=<sorted, comma separated> when there are any. */
    @Transactional
    public Claim add(String sheet, String user, Long personId, BigDecimal amount, LocalDate date, String note,
            String corrects, String ref, String tags) {
        String r = Claim.normalRef(ref);
        if (r != null && claims.existsBySheetIdAndRefKey(sheet, Claim.refKeyOf(r))) {
            throw new ClaimRefException(r);
        }
        Person person = requirePerson(sheet, personId);
        requireCorrection(sheet, personId, amount, corrects, null);
        LocalDate on = date != null ? date : sheets.claimDateDefault(sheet);
        person.requireClaimable(on);
        // A claim belongs to the period containing its due-by, fixed now as the terms-th business day
        // after its date, skipping weekends and the sheet's holidays as they stand now.
        int terms = termsFor(sheet, person);
        LocalDate dueBy = holidays.businessDaysAfter(sheet, on, terms);
        periods.requireOpen(sheet, dueBy);
        Claim fresh = new Claim(sheet, personId, amount, on, note, corrects, dueBy, terms);
        fresh.ref(r);
        fresh.tags(tags);
        boolean late = periods.softClosedOn(sheet, dueBy) != null;
        if (late) {
            fresh.markLateEntry();
        }
        fresh.markAdded(claims.nextAddedSeq());
        Claim claim = claims.saveAndFlush(fresh);
        logStatus(sheet, user, person, claim);
        noteTags(sheet, claim);
        record("CLAIM_ADDED", sheet, user, person, claim, claim.getNumber(),
                (r != null ? " ref=" + r : "")
                        + (claim.getTags().isEmpty() ? "" : " tags=" + String.join(",", claim.getTags())));
        if (late) {
            record("LATE_ENTRY", sheet, user, person, claim);
        }
        return claim;
    }

    /** The claim of the id, on whatever sheet it is. */
    @Transactional(readOnly = true)
    public Optional<Claim> find(Long id) {
        return claims.findById(id);
    }

    /** Changes a DRAFT claim's amount, date and note; a missing date takes the sheet's today. Any other
     *  claim is refused: an open claim is changed by voiding it and adding a new one. */
    @Transactional
    public Claim update(String sheet, String user, Long personId, Long id, BigDecimal amount, LocalDate date,
            String note, String corrects, String ref) {
        return update(sheet, user, personId, id, amount, date, note, corrects, ref, null);
    }

    /** Changes a DRAFT claim's amount, date, note, reference and tags (comma separated; blank for none;
     *  null keeps the claim's tags). */
    @Transactional
    public Claim update(String sheet, String user, Long personId, Long id, BigDecimal amount, LocalDate date,
            String note, String corrects, String ref, String tags) {
        Claim claim = claims.findByIdAndSheetIdAndPersonId(id, sheet, personId)
                .orElseThrow(() -> new ClaimNotFoundException(sheet, personId, id));
        if (claim.getStatus() != ClaimStatus.DRAFT) {
            throw new ClaimNotEditableException(id, claim.getStatus());
        }
        LocalDate today = sheets.today(sheet);
        if (claim.isLockedAgainst(user.strip(), today)) {
            throw new ClaimLockedException(id, claim.lockHolder(today));
        }
        LocalDate on = date != null ? date : today;
        periods.requireOpen(sheet, claim.getDueBy());
        Person person = requirePerson(sheet, personId);
        person.requireClaimable(on);
        requireCorrection(sheet, personId, amount, corrects, id);
        if (lines.existsByClaimId(id) && amount.compareTo(claim.getAmount()) != 0) {
            throw new ClaimLineException("A claim with lines takes its amount from them");
        }
        String r = Claim.normalRef(ref);
        if (r != null && claims.existsBySheetIdAndRefKeyAndIdNot(sheet, Claim.refKeyOf(r), id)) {
            throw new ClaimRefException(r);
        }
        claim.update(amount, on, note, corrects);
        claim.editedBy(user.strip());
        claim.ref(r);
        if (tags != null) {
            claim.tags(tags);
        }
        claim.unlock();
        claims.flush();
        noteTags(sheet, claim);
        record("CLAIM_EDITED", sheet, user, person, claim);
        return claim;
    }

    /**
     * Opens the claim's editor for the user: locks the claim against every other user until the
     * editor is saved or cancelled, or the sheet's today changes. Refused, taking no lock, for a claim
     * that cannot be edited (not a DRAFT, or due by a date in a closed period) and for one another user holds.
     * Any other lock the user holds on the same person's claims is released (one editor per person).
     */
    @Transactional
    public Claim lock(String sheet, String user, Long personId, Long id) {
        Claim claim = requireClaim(sheet, personId, id);
        if (claim.getStatus() != ClaimStatus.DRAFT) {
            throw new ClaimNotEditableException(id, claim.getStatus());
        }
        periods.requireOpen(sheet, claim.getDueBy());
        LocalDate today = sheets.today(sheet);
        String who = user.strip();
        if (claim.isLockedAgainst(who, today)) {
            throw new ClaimLockedException(id, claim.lockHolder(today));
        }
        for (Claim other : claims.findBySheetIdAndPersonId(sheet, personId)) {
            if (!other.getId().equals(id) && who.equals(other.lockHolder(today))) {
                other.unlock();
            }
        }
        claim.lock(who, today);
        claims.flush();
        return claim;
    }

    /** Closes the claim's editor: releases the lock the user holds on it (nothing else changes). */
    @Transactional
    public Claim unlock(String sheet, String user, Long personId, Long id) {
        Claim claim = requireClaim(sheet, personId, id);
        LocalDate today = sheets.today(sheet);
        if (user.strip().equals(claim.lockHolder(today))) {
            claim.unlock();
            claims.flush();
        }
        return claim;
    }

    /**
     * Moves a claim to the next status, writing CLAIM_OPENED, CLAIM_SETTLED or CLAIM_VOIDED. Only a
     * DRAFT is opened and only an OPEN claim is settled; a clerk's settle whose due is above the
     * clerk limit leaves the claim PENDING instead (CLAIM_PENDING) for a steward to approve or reject.
     */
    @Transactional
    public Claim changeStatus(String sheet, String user, Long personId, Long id, ClaimStatus next) {
        return changeStatus(sheet, user, personId, id, next, null);
    }

    /**
     * As {@link #changeStatus(String, String, Long, Long, ClaimStatus)}, a void naming its reason: while
     * the sheet's list of void reasons is not empty a void needs one from it, and CLAIM_VOIDED ends
     * with reason=<reason> when one is given.
     */
    @Transactional
    public Claim changeStatus(String sheet, String user, Long personId, Long id, ClaimStatus next,
            String voidReason) {
        return changeStatus(sheet, user, personId, id, next, voidReason, false);
    }

    /**
     * Before a part-settle splits an OPEN claim: the user must be one who may settle, and the
     * four-eyes rule and the proof rule are judged on the original claim (its opener or last editor
     * may not part-settle it, and its due above the proof threshold needs its proofs).
     */
    @Transactional(readOnly = true)
    public void requirePartSettle(String sheet, String user, Long personId, Long id) {
        Claim claim = requireClaim(sheet, personId, id);
        if (claim.getStatus() != ClaimStatus.OPEN) {
            throw new ClaimStatusException(id, claim.getStatus(), ClaimStatus.SETTLED);
        }
        if (!access.may(sheet, user, Action.settle)) {
            throw new ClaimPermissionException("A " + access.roleOf(sheet, user) + " may not "
                    + Action.settle.key() + " a claim on this sheet");
        }
        if (claim.handledBy(user)) {
            throw new ClaimFourEyesException(id, user.strip());
        }
        Person person = requirePerson(sheet, personId);
        requireProof(sheet, person, claim, shownDue(sheet, person, claim));
    }

    /**
     * Settles the claim a part-settle has just split off, as the settle button does (PENDING when
     * the clerk limit says so), save that the four-eyes and proof rules were judged on the original.
     */
    @Transactional
    public Claim settleSplitPart(String sheet, String user, Long personId, Long id) {
        return changeStatus(sheet, user, personId, id, ClaimStatus.SETTLED, null, true);
    }

    /**
     * Settles an OPEN claim as the settle button does, its figure frozen at its due as of a date (as
     * worked out from the as-of view); CLAIM_SETTLED ends with on=<date>.
     */
    @Transactional
    public Claim settleAsOf(String sheet, String user, Long personId, Long id, LocalDate on, BigDecimal due) {
        return changeStatus(sheet, user, personId, id, ClaimStatus.SETTLED, null, false, on, due);
    }

    private Claim changeStatus(String sheet, String user, Long personId, Long id, ClaimStatus next,
            String voidReason, boolean judgedOnOriginal) {
        return changeStatus(sheet, user, personId, id, next, voidReason, judgedOnOriginal, null, null);
    }

    private Claim changeStatus(String sheet, String user, Long personId, Long id, ClaimStatus next,
            String voidReason, boolean judgedOnOriginal, LocalDate settleOn, BigDecimal dueOn) {
        Claim claim = requireClaim(sheet, personId, id);
        if ((next == ClaimStatus.OPEN && claim.getStatus() != ClaimStatus.DRAFT)
                || (next == ClaimStatus.SETTLED && claim.getStatus() != ClaimStatus.OPEN)
                || next == ClaimStatus.PENDING || next == ClaimStatus.DRAFT || next == ClaimStatus.DELETED
                || claim.getStatus() == ClaimStatus.DELETED) {
            throw new ClaimStatusException(id, claim.getStatus(), next);
        }
        Action action = switch (next) {
            case OPEN -> Action.open;
            case SETTLED -> Action.settle;
            default -> Action.void_;
        };
        if (!access.may(sheet, user, action)) {
            throw new ClaimPermissionException("A " + access.roleOf(sheet, user) + " may not " + action.key()
                    + " a claim on this sheet");
        }
        boolean voidsSettled = next == ClaimStatus.VOID && claim.getStatus() == ClaimStatus.SETTLED;
        if (voidsSettled) {
            requireMayVoidSettled(sheet, user, claim);
        }
        if (next == ClaimStatus.SETTLED && !judgedOnOriginal && claim.handledBy(user)) {
            throw new ClaimFourEyesException(id, user.strip());
        }
        if (next == ClaimStatus.SETTLED && claim.isDeferredOn(sheets.today(sheet))) {
            throw new ClaimDeferException("Claim " + id + " is deferred until " + claim.getDeferredUntil()
                    + " and cannot be settled before then");
        }
        periods.requireOpen(sheet, claim.getDueBy());
        String reason = next == ClaimStatus.VOID ? voidReasons.requireReason(sheet, voidReason) : null;
        Person person = requirePerson(sheet, personId);
        BigDecimal shownDue = null;
        if (next == ClaimStatus.OPEN) {
            String flag = person.flagOn(sheets.today(sheet));
            if (flag != null && !access.isSteward(sheet, user)) {
                throw new PersonFlaggedException(person.getName(), flag, person.getFlagUntil());
            }
            requireNote(sheet, claim, shownDue(sheet, person, claim));
            requireUnderCap(sheet, claim);
            requireUnderMaxOpen(sheet, claim);
            if (needsReview(sheet, person, claim)) {
                next = ClaimStatus.REVIEW;
            }
        }
        if (next == ClaimStatus.SETTLED) {
            shownDue = settleOn != null ? dueOn : shownDue(sheet, person, claim);
            if (!judgedOnOriginal) {
                requireProof(sheet, person, claim, shownDue);
            }
            if (!access.maySettle(sheet, user, person.gradeOn(sheets.today(sheet)), claim.getDate(), shownDue)) {
                next = ClaimStatus.PENDING;
            }
        }
        claim.changeStatus(next);
        switch (next) {
            case OPEN -> claim.openedBy(user.strip());
            case SETTLED -> {
                numberOnSettle(sheet, claim);
                claim.settledDue(shownDue);
            }
            case VOID -> claim.voidReason(reason);
            case REVIEW -> {
                claim.openedBy(user.strip());
                claim.sentToReview(sheets.today(sheet));
            }
            case PENDING -> claim.wentPending(sheets.today(sheet));
            default -> {
            }
        }
        claims.flush();
        logStatus(sheet, user, person, claim);
        String event = switch (next) {
            case OPEN -> "CLAIM_OPENED";
            case PENDING -> "CLAIM_PENDING";
            case SETTLED -> "CLAIM_SETTLED";
            case VOID -> "CLAIM_VOIDED";
            case REVIEW -> "CLAIM_REVIEW";
            case DRAFT, DELETED -> throw new IllegalStateException();
        };
        String extra = next == ClaimStatus.SETTLED ? dueField(claim)
                : voidsSettled ? " reversed=" + figure(claim.getSettledDue()) : "";
        if (reason != null) {
            extra += " reason=" + reason;
        }
        if (settleOn != null && next == ClaimStatus.SETTLED) {
            extra += " on=" + settleOn;
        }
        record(event, sheet, user, person, claim, claim.getNumber(), extra);
        if (next == ClaimStatus.SETTLED) {
            watches.notifyWatchers(sheet, user, person, claim.getNumber());
        }
        return claim;
    }

    /**
     * Deletes a DRAFT claim: it becomes DELETED, counts nowhere and cannot be edited, opened or voided;
     * its log gains a DELETED line and CLAIM_DELETED is written. Any other status, a claim due by a
     * date in a closed period, or one whose editor another user holds open, is refused.
     */
    @Transactional
    public Claim delete(String sheet, String user, Long personId, Long id) {
        Claim claim = requireClaim(sheet, personId, id);
        if (claim.getStatus() != ClaimStatus.DRAFT) {
            throw new ClaimStatusException(id, claim.getStatus(), ClaimStatus.DELETED);
        }
        LocalDate today = sheets.today(sheet);
        if (claim.isLockedAgainst(user.strip(), today)) {
            throw new ClaimLockedException(id, claim.lockHolder(today));
        }
        periods.requireOpen(sheet, claim.getDueBy());
        Person person = requirePerson(sheet, personId);
        claim.changeStatus(ClaimStatus.DELETED);
        claim.unlock();
        claims.flush();
        logStatus(sheet, user, person, claim);
        record("CLAIM_DELETED", sheet, user, person, claim);
        return claim;
    }

    /**
     * Restores a DELETED claim to DRAFT, only on the sheet-today it was deleted (its log's last
     * DELETED line); its log gains a DRAFT line and CLAIM_RESTORED is written. Refused on a later day,
     * for a claim not DELETED, and for one due by a date in a closed period.
     */
    @Transactional
    public Claim restore(String sheet, String user, Long personId, Long id) {
        Claim claim = requireClaim(sheet, personId, id);
        if (claim.getStatus() != ClaimStatus.DELETED) {
            throw new ClaimStatusException(id, claim.getStatus(), ClaimStatus.DRAFT);
        }
        LocalDate today = sheets.today(sheet);
        LocalDate deletedOn = null;
        for (ClaimLogEntry e : log.findByClaimIdOrderByIdAsc(claim.getId())) {
            if (e.getStatus() == ClaimStatus.DELETED) {
                deletedOn = e.getOn();
            }
        }
        if (!today.equals(deletedOn)) {
            throw new ClaimStatusException(id, claim.getStatus(), ClaimStatus.DRAFT);
        }
        periods.requireOpen(sheet, claim.getDueBy());
        Person person = requirePerson(sheet, personId);
        claim.changeStatus(ClaimStatus.DRAFT);
        claims.flush();
        logStatus(sheet, user, person, claim);
        record("CLAIM_RESTORED", sheet, user, person, claim);
        return claim;
    }

    /** Marks a claim just settled (or left PENDING) by a bulk settle with the batch's number. */
    @Transactional
    public void markSettleBatch(Claim claim, int batch) {
        Claim c = claims.findById(claim.getId()).orElseThrow();
        c.settleBatch(batch);
        claims.flush();
    }

    /** Days after its settlement (the status log's first SETTLED date) a steward may still void a SETTLED claim. */
    static final int VOID_SETTLED_DAYS = 7;

    /**
     * Only a steward may void a SETTLED claim, and only within {@value #VOID_SETTLED_DAYS} days of its
     * settlement by the sheet's today.
     */
    private void requireMayVoidSettled(String sheet, String user, Claim claim) {
        if (!access.isSteward(sheet, user)) {
            throw new ClaimPermissionException("Only a steward may void a settled claim");
        }
        LocalDate settledOn = log.findByClaimIdOrderByIdAsc(claim.getId()).stream()
                .filter(e -> e.getStatus() == ClaimStatus.SETTLED)
                .map(ClaimLogEntry::getOn)
                .findFirst()
                .orElse(null);
        if (settledOn == null || sheets.today(sheet).isAfter(settledOn.plusDays(VOID_SETTLED_DAYS))) {
            throw new ClaimStatusException(claim.getId(), claim.getStatus(), ClaimStatus.VOID);
        }
    }

    /**
     * Refuses to open a claim belonging (by its due-by) to a period with a claim cap when its person
     * already has that many OPEN or PENDING claims in the period.
     */
    private void requireUnderCap(String sheet, Claim claim) {
        Period period = PeriodService.of(periods.list(sheet), claim.getDueBy());
        if (period == null || period.getCap() == null) {
            return;
        }
        sheets.lock(sheet); // claims of one person opened at once are counted one after the other
        long held = claims.findBySheetIdAndPersonId(sheet, claim.getPersonId()).stream()
                .filter(c -> !c.getId().equals(claim.getId()) && c.getStatus().isOpen()
                        && c.getDueBy() != null && period.contains(c.getDueBy()))
                .count();
        if (held >= period.getCap()) {
            throw new ClaimCapException(period.getName(), period.getCap());
        }
    }

    /**
     * Refuses to open a claim when the sheet has a maximum of open claims per person and its person
     * already has that many OPEN or PENDING claims.
     */
    private void requireUnderMaxOpen(String sheet, Claim claim) {
        Integer max = sheets.maxOpen(sheet);
        if (max == null) {
            return;
        }
        sheets.lock(sheet); // claims of one person opened at once are counted one after the other
        long held = claims.findBySheetIdAndPersonId(sheet, claim.getPersonId()).stream()
                .filter(c -> !c.getId().equals(claim.getId()) && c.getStatus().isOpen())
                .count();
        if (held >= max) {
            throw new ClaimMaxOpenException(max);
        }
    }

    /**
     * Gives a claim being settled (or approved) the next number in its sequence, by the date that
     * places it then; a claim already numbered (before numbering moved to settlement) keeps its number.
     */
    private void numberOnSettle(String sheet, Claim claim) {
        if (claim.getNumber() != null) {
            return;
        }
        if (sheets.numbersByPeriod(sheet)) {
            // Numbered within its period (or X when in none), counting from 1 in each; the
            // sheet's row stays locked so claims opened at once get different numbers.
            sheets.lock(sheet);
            numberInPeriod(sheet, claim, PeriodService.of(periods.list(sheet), claim.getDueBy()));
        } else {
            numberInFiscalYear(sheet, claim);
        }
    }

    /**
     * Gives a moved claim the next number in the sequence it would be numbered in now (the sheet's,
     * or its period's when per-period numbering is on); its old place is retired, never given out
     * again. A draft, having no number, gets none.
     */
    private void renumber(String sheet, Claim claim) {
        if (claim.getNumber() == null) {
            return;
        }
        if (claim.getNumberSeries() != null && claim.getNumberSeq() != null) {
            retired.save(new RetiredNumber(sheet, claim.getNumberSeries(), claim.getNumberSeq()));
            claim.clearSeries();
            claims.flush();
        }
        if (sheets.numbersByPeriod(sheet)) {
            sheets.lock(sheet);
            numberInPeriod(sheet, claim, PeriodService.of(periods.list(sheet), claim.getDueBy()));
        } else {
            numberInFiscalYear(sheet, claim);
        }
    }

    /**
     * Gives the claim the next sheet-wide number: <FY>-<n>, counting from 1 within the fiscal year of
     * the date that places it in a period (its due-by), the sequence shared across the sheet's tree.
     */
    private void numberInFiscalYear(String sheet, Claim claim) {
        LocalDate placed = claim.getDueBy() != null ? claim.getDueBy() : claim.getDate();
        String fy = net.officefloor.hq.app.sheet.Sheet.fiscalYearOf(placed, sheets.fiscalStartMonth(sheet));
        claim.number(fy, fy, sheets.nextFiscalNumber(sheet, fy));
    }

    /** Gives the claim the next place in its period's series (or X's when in none), past every place
     *  given out or retired; the caller holds the sheet's lock. */
    private void numberInPeriod(String sheet, Claim claim, Period period) {
        String series = period == null ? "X" : "P" + period.getId();
        Integer last = claims.lastInSeries(sheet, series);
        Integer gone = retired.lastInSeries(sheet, series);
        int top = Math.max(last == null ? 0 : last, gone == null ? 0 : gone);
        claim.number(series, period == null ? "X" : period.getName(), top + 1);
    }

    /**
     * A steward re-dates an OPEN or PENDING claim (not one whose due-by is in a closed period, nor to a
     * date after its person's retirement), writing CLAIM_REDATED (with the new date and
     * number) ending old=<old date> new=<new date>. Its due-by and any statement binding stay; its
     * period (which follows its due-by) and its number stay as they are.
     */
    @Transactional
    public Claim redate(String sheet, String user, Long personId, Long id, LocalDate date) {
        Claim claim = requireClaim(sheet, personId, id);
        if (!access.isSteward(sheet, user)) {
            throw new ClaimRedateException("Only a steward re-dates a claim");
        }
        if (!claim.getStatus().isOpen()) {
            throw new ClaimRedateException("Claim " + id + " is " + claim.getStatus()
                    + "; only an OPEN or PENDING claim is re-dated");
        }
        // The claim's period follows its due-by, which a re-date leaves as it is: so its period and
        // number stay too.
        periods.requireOpen(sheet, claim.getDueBy());
        Person person = requirePerson(sheet, personId);
        person.requireClaimable(date);
        LocalDate old = claim.getDate();
        claim.redate(date);
        claims.flush();
        record("CLAIM_REDATED", sheet, user, person, claim, claim.getNumber(), " old=" + old + " new=" + date);
        return claim;
    }

    /**
     * A steward sets the due-by of a DRAFT, OPEN or PENDING claim directly (neither its old nor its new
     * due-by in a closed period), writing CLAIM_DUE_BY_SET ending old=<old due-by> new=<new due-by>.
     * The due-by stays as set: a holiday added later does not move it. Overdue, the late charge, grace
     * and the claim's period follow it.
     */
    @Transactional
    public Claim setDueBy(String sheet, String user, Long personId, Long id, LocalDate dueBy) {
        Claim claim = requireClaim(sheet, personId, id);
        if (!access.isSteward(sheet, user)) {
            throw new ClaimDueBySetException("Only a steward sets a claim's due-by");
        }
        if (claim.getStatus() != ClaimStatus.DRAFT && !claim.getStatus().isOpen()) {
            throw new ClaimDueBySetException("Claim " + id + " is " + claim.getStatus()
                    + "; only a DRAFT, OPEN or PENDING claim's due-by is set");
        }
        periods.requireOpen(sheet, claim.getDueBy());
        periods.requireOpen(sheet, dueBy);
        Person person = requirePerson(sheet, personId);
        LocalDate old = claim.getDueBy();
        claim.setDueByDirectly(dueBy);
        claims.flush();
        record("CLAIM_DUE_BY_SET", sheet, user, person, claim, claim.getNumber(), " old=" + old + " new=" + dueBy);
        return claim;
    }

    /**
     * Holds an OPEN or PENDING claim, or releases it when held, writing CLAIM_HELD or CLAIM_RELEASED.
     * A held claim still counts in every total; any other status is refused.
     */
    @Transactional
    public Claim toggleHold(String sheet, String user, Long personId, Long id) {
        Claim claim = requireClaim(sheet, personId, id);
        if (!claim.getStatus().isOpen()) {
            throw new ClaimHoldException("Claim " + id + " is " + claim.getStatus()
                    + "; only an OPEN or PENDING claim is held or released");
        }
        Person person = requirePerson(sheet, personId);
        boolean hold = !claim.isHeld();
        claim.hold(hold);
        claims.flush();
        record(hold ? "CLAIM_HELD" : "CLAIM_RELEASED", sheet, user, person, claim);
        return claim;
    }

    /**
     * A steward waives the late charge of an OPEN or PENDING claim not already waived, writing
     * CLAIM_WAIVED. The claim bears no late charge from then on, whatever its overdue state.
     */
    @Transactional
    public Claim waive(String sheet, String user, Long personId, Long id) {
        Claim claim = requireClaim(sheet, personId, id);
        if (!access.isSteward(sheet, user)) {
            throw new ClaimWaiveException("Only a steward waives a claim's late charge");
        }
        if (!claim.getStatus().isOpen()) {
            throw new ClaimWaiveException("Claim " + id + " is " + claim.getStatus()
                    + "; only an OPEN or PENDING claim's late charge is waived");
        }
        if (claim.isWaived()) {
            throw new ClaimWaiveException("Claim " + id + "'s late charge is already waived");
        }
        Person person = requirePerson(sheet, personId);
        claim.waive(sheets.today(sheet));
        claims.flush();
        record("CLAIM_WAIVED", sheet, user, person, claim);
        return claim;
    }

    /**
     * Splits an amount (more than 0.00 and less than the claim's amount) off an OPEN claim (not a
     * deferred one, nor one in a closed period): the claim keeps the rest and is freed from any
     * statement; a new OPEN claim of the same person with the split-off amount, the same date and
     * note, no number (given at settlement), opened by the user and with a due-by fixed now from the terms in force
     * on the sheet's today, shows the original's number as split-from. A user whose role may not open a claim
     * cannot split one. Writes CLAIM_SPLIT (the original, ending into=<new number, if any>) then
     * CLAIM_OPENED for the new claim.
     */
    @Transactional
    public Claim split(String sheet, String user, Long personId, Long id, BigDecimal amount) {
        Claim claim = requireClaim(sheet, personId, id);
        if (claim.getStatus() != ClaimStatus.OPEN) {
            throw new ClaimSplitException("Claim " + id + " is " + claim.getStatus() + "; only an OPEN claim is split");
        }
        if (claim.isDeferredOn(sheets.today(sheet))) {
            throw new ClaimSplitException("Claim " + id + " is deferred and cannot be split");
        }
        if (!access.may(sheet, user, Action.open)) {
            throw new ClaimPermissionException("A " + access.roleOf(sheet, user) + " may not open a claim on this sheet");
        }
        if (amount.signum() <= 0 || amount.compareTo(claim.getAmount()) >= 0) {
            throw new ClaimSplitException("The amount split off must be more than 0.00 and less than the claim's amount");
        }
        periods.requireOpen(sheet, claim.getDueBy());
        Person person = requirePerson(sheet, personId);
        LocalDate on = claim.getDate();
        claim.reduceBy(amount);
        claim.unbindFromStatement();
        int partTerms = termsFor(sheet, person);
        Claim part = new Claim(sheet, personId, amount, on, claim.getNote(), null,
                holidays.businessDaysAfter(sheet, on, partTerms), partTerms);
        if (periods.softClosedOn(sheet, part.getDueBy()) != null) {
            // Its due-by, fixed now, falls in a soft-closed period: the period takes it as a late entry.
            part.markLateEntry();
        }
        part.changeStatus(ClaimStatus.OPEN);
        part.openedBy(user.strip());
        part.splitFrom(claim.getNumber());
        part.tags(String.join(",", claim.getTags()));
        part.markAdded(claims.nextAddedSeq());
        part = claims.saveAndFlush(part);
        logStatus(sheet, user, person, part);
        record("CLAIM_SPLIT", sheet, user, person, claim, claim.getNumber(), " into=" + (part.getNumber() == null ? "" : part.getNumber()));
        record("CLAIM_OPENED", sheet, user, person, part);
        return part;
    }

    /**
     * Defers an OPEN claim (not one in a closed period) until a date after the sheet's today, writing
     * CLAIM_DEFERRED ending until=<date>. Until today reaches that date the claim counts in no total,
     * is not overdue, cannot be settled and is left unbound by a statement. A claim a statement binds
     * stays as it is while bound: the deferral takes effect once the binding ends.
     */
    @Transactional
    public Claim defer(String sheet, String user, Long personId, Long id, LocalDate until) {
        Claim claim = requireClaim(sheet, personId, id);
        if (claim.getStatus() != ClaimStatus.OPEN) {
            throw new ClaimDeferException("Claim " + id + " is " + claim.getStatus() + "; only an OPEN claim is deferred");
        }
        if (!until.isAfter(sheets.today(sheet))) {
            throw new ClaimDeferException("A claim is deferred to a date after the sheet's today");
        }
        periods.requireOpen(sheet, claim.getDueBy());
        Person person = requirePerson(sheet, personId);
        claim.deferUntil(until);
        claims.flush();
        record("CLAIM_DEFERRED", sheet, user, person, claim, claim.getNumber(), " until=" + until);
        return claim;
    }

    /**
     * A steward (or the person's approver) other than its opener approves a PENDING claim: it becomes SETTLED with its live due
     * (late charge included) frozen at this moment, writing CLAIM_APPROVED.
     */
    @Transactional
    public Claim approve(String sheet, String user, Long personId, Long id) {
        Claim claim = requireClaim(sheet, personId, id);
        if (claim.getStatus() != ClaimStatus.PENDING) {
            throw new ClaimStatusException(id, claim.getStatus(), ClaimStatus.SETTLED);
        }
        if (!access.isSteward(sheet, user) && !requirePerson(sheet, personId).approvedBy(user)) {
            throw new ClaimApprovalException("Only a steward or the person's approver approves a pending claim");
        }
        if (claim.handledBy(user)) {
            throw new ClaimApprovalException("Claim " + id + " was opened or last edited by " + user.strip()
                    + ", who cannot approve it");
        }
        periods.requireOpen(sheet, claim.getDueBy());
        Person person = requirePerson(sheet, personId);
        BigDecimal due = shownDue(sheet, person, claim);
        requireProof(sheet, person, claim, due);
        claim.changeStatus(ClaimStatus.SETTLED);
        numberOnSettle(sheet, claim);
        claim.settledDue(due);
        claims.flush();
        logStatus(sheet, user, person, claim);
        record("CLAIM_APPROVED", sheet, user, person, claim, claim.getNumber(), dueField(claim));
        watches.notifyWatchers(sheet, user, person, claim.getNumber());
        return claim;
    }

    /**
     * A steward reviews a REVIEW claim: it becomes OPEN (numbered only at settlement), writing
     * CLAIM_REVIEWED then CLAIM_OPENED. Who opened it stays the user who sent it to review.
     */
    @Transactional
    public Claim review(String sheet, String user, Long personId, Long id) {
        Claim claim = requireClaim(sheet, personId, id);
        if (claim.getStatus() != ClaimStatus.REVIEW) {
            throw new ClaimStatusException(id, claim.getStatus(), ClaimStatus.OPEN);
        }
        if (!access.isSteward(sheet, user)) {
            throw new ClaimApprovalException("Only a steward reviews a claim");
        }
        periods.requireOpen(sheet, claim.getDueBy());
        Person person = requirePerson(sheet, personId);
        String openedBy = claim.getOpenedBy();
        claim.changeStatus(ClaimStatus.OPEN);
        claim.openedBy(openedBy != null ? openedBy : user.strip());
        claims.flush();
        logStatus(sheet, user, person, claim);
        record("CLAIM_REVIEWED", sheet, user, person, claim, null, "");
        record("CLAIM_OPENED", sheet, user, person, claim, claim.getNumber(), "");
        return claim;
    }

    /**
     * A steward assigns a REVIEW claim's review to a user (not blank), writing REVIEW_ASSIGNED
     * ending user=<user>. The claim keeps showing the user once reviewed.
     */
    @Transactional
    public Claim assignReview(String sheet, String user, Long personId, Long id, String assignee) {
        Claim claim = requireClaim(sheet, personId, id);
        if (!access.isSteward(sheet, user)) {
            throw new ClaimReviewAssignException("Only a steward assigns a claim's review");
        }
        if (claim.getStatus() != ClaimStatus.REVIEW) {
            throw new ClaimReviewAssignException("Claim " + id + " is " + claim.getStatus()
                    + "; only a REVIEW claim's review is assigned");
        }
        String to = assignee == null ? "" : assignee.strip();
        if (to.isEmpty()) {
            throw new ClaimReviewAssignException("A review is assigned to a user");
        }
        Person person = requirePerson(sheet, personId);
        claim.assignReview(to);
        claims.flush();
        record("REVIEW_ASSIGNED", sheet, user, person, claim, null, " user=" + to);
        return claim;
    }

    /** Whether a claim being opened goes to REVIEW: its due is above the review threshold in force on its date. */
    private boolean needsReview(String sheet, Person person, Claim claim) {
        BigDecimal threshold = sheets.settings(sheet).reviewThresholdOn(claim.getDate());
        if (threshold == null) {
            return false;
        }
        BigDecimal due = shownDue(sheet, person, claim);
        return due != null && due.compareTo(threshold) > 0;
    }

    /**
     * Raises the claim's proofs count, and its count of the kind (null: none chosen, a receipt), by
     * one, writing CLAIM_PROOF_ADDED ending proofs=<count>, then kind=<kind> when one was chosen. A
     * SETTLED or VOID claim, or one in a closed period, takes no proof.
     */
    @Transactional
    public Claim addProof(String sheet, String user, Long personId, Long id, ProofKind kind) {
        Claim claim = requireClaim(sheet, personId, id);
        if (claim.getStatus() == ClaimStatus.SETTLED || claim.getStatus() == ClaimStatus.VOID
                || claim.getStatus() == ClaimStatus.DELETED) {
            throw new ClaimProofException("Claim " + id + " is " + claim.getStatus() + " and takes no proof");
        }
        periods.requireOpen(sheet, claim.getDueBy());
        Person person = requirePerson(sheet, personId);
        claim.addProof(kind == null ? ProofKind.RECEIPT : kind);
        claims.flush();
        record("CLAIM_PROOF_ADDED", sheet, user, person, claim, claim.getNumber(), " proofs=" + claim.getProofs()
                + (kind == null ? "" : " kind=" + kind.code()));
        return claim;
    }

    /**
     * Reminds an OPEN or PENDING claim, writing REMIND, and shows the sheet's today as its reminded
     * date. A claim is reminded at most once per sheet-today.
     */
    @Transactional
    public Claim remind(String sheet, String user, Long personId, Long id) {
        Claim claim = requireClaim(sheet, personId, id);
        if (claim.getStatus() != ClaimStatus.OPEN && claim.getStatus() != ClaimStatus.PENDING) {
            throw new ClaimRemindException("Claim " + id + " is " + claim.getStatus() + " and cannot be reminded");
        }
        LocalDate today = sheets.today(sheet);
        if (today.equals(claim.getRemindedOn())) {
            throw new ClaimRemindException("Claim " + id + " was already reminded on " + today);
        }
        Person person = requirePerson(sheet, personId);
        LocalDate previous = claim.getRemindedOn();
        Integer gap = sheets.escalateAfter(sheet);
        boolean escalate = gap != null && previous != null && !claim.isEscalated()
                && !previous.plusDays(gap).isAfter(today);
        claim.remind(today);
        if (escalate) {
            claim.escalate();
        }
        claims.flush();
        record("REMIND", sheet, user, person, claim);
        if (escalate) {
            record("ESCALATE", sheet, user, person, claim);
        }
        return claim;
    }

    /** Refuses to open a claim whose due is above the note threshold in force on its date while its
     *  note is empty. */
    private void requireNote(String sheet, Claim claim, BigDecimal due) {
        BigDecimal threshold = sheets.noteThreshold(sheet, claim.getDate());
        if (threshold != null && due != null && due.compareTo(threshold) > 0
                && (claim.getNote() == null || claim.getNote().isBlank())) {
            throw new ClaimNoteException("Claim " + claim.getId() + " has a due of " + due.toPlainString()
                    + ", above the note threshold of " + threshold.toPlainString() + ", and needs a note to be opened");
        }
    }

    /** Refuses to settle or approve a claim whose due is above the proof threshold in force on its
     *  date (its person's grade's own when one is in force, else the sheet's) while it has no proof,
     *  or, while the sheet's proof kinds are set, no proof of one of the listed kinds. */
    private void requireProof(String sheet, Person person, Claim claim, BigDecimal due) {
        BigDecimal threshold = sheets.settings(sheet).proofThresholdOn(person.gradeOn(claim.getDate()), claim.getDate());
        if (threshold == null || due == null || due.compareTo(threshold) <= 0) {
            return;
        }
        if (claim.getProofs() == 0) {
            throw new ClaimProofException("Claim " + claim.getId() + " has a due of " + due.toPlainString()
                    + ", above the proof threshold of " + threshold.toPlainString() + ", and needs a proof");
        }
        List<ProofKind> kinds = ProofKind.listOf(sheets.proofKinds(sheet));
        for (ProofKind kind : kinds == null ? List.<ProofKind>of() : kinds) {
            if (claim.getProofs(kind) == 0) {
                throw new ClaimProofException("Claim " + claim.getId() + " has a due of " + due.toPlainString()
                        + ", above the proof threshold of " + threshold.toPlainString() + ", and needs a "
                        + kind.code() + " proof");
            }
        }
    }

    /**
     * A steward re-settles a SETTLED claim (not one in a closed period): its settled due is frozen
     * again at the figure it would have today as an open claim bound by no statement (today's rates,
     * grades, floor and late charge), writing a SETTLED log line and CLAIM_RESETTLED ending
     * old=<previous figure> new=<new figure>.
     */
    @Transactional
    public Claim resettle(String sheet, String user, Long personId, Long id) {
        Claim claim = requireClaim(sheet, personId, id);
        if (!access.isSteward(sheet, user)) {
            throw new ClaimResettleException("Only a steward re-settles a claim");
        }
        if (claim.getStatus() != ClaimStatus.SETTLED) {
            throw new ClaimStatusException(id, claim.getStatus(), ClaimStatus.SETTLED);
        }
        periods.requireOpen(sheet, claim.getDueBy());
        Person person = requirePerson(sheet, personId);
        BigDecimal old = claim.getSettledDue();
        BigDecimal now = openUnboundDue(sheet, person, claim);
        claim.settledDue(now);
        claims.flush();
        logStatus(sheet, user, person, claim);
        record("CLAIM_RESETTLED", sheet, user, person, claim, claim.getNumber(),
                " old=" + figure(old) + " new=" + figure(now));
        watches.notifyWatchers(sheet, user, person, claim.getNumber());
        return claim;
    }

    /**
     * A steward (or the person's approver) rejects a PENDING claim with a reason: it is OPEN again (bound again by its
     * person's last statement if that included it), writing CLAIM_REJECTED.
     */
    @Transactional
    public Claim reject(String sheet, String user, Long personId, Long id, String reason) {
        Claim claim = requireClaim(sheet, personId, id);
        if (claim.getStatus() != ClaimStatus.PENDING) {
            throw new ClaimStatusException(id, claim.getStatus(), ClaimStatus.OPEN);
        }
        if (!access.isSteward(sheet, user) && !requirePerson(sheet, personId).approvedBy(user)) {
            throw new ClaimApprovalException("Only a steward or the person's approver rejects a pending claim");
        }
        periods.requireOpen(sheet, claim.getDueBy());
        Person person = requirePerson(sheet, personId);
        claim.changeStatus(ClaimStatus.OPEN);
        claims.flush();
        logStatus(sheet, user, person, claim);
        record("CLAIM_REJECTED", sheet, user, person, claim, claim.getNumber(), " reason=" + reason.strip());
        return claim;
    }

    /**
     * A user whose role may reassign (by default a steward) moves a DRAFT, OPEN or PENDING claim to another person on the sheet, writing
     * CLAIM_REASSIGNED (naming the new person, with its new number) ending from=<old name> to=<new name>. The claim takes
     * the next number in its sequence (a draft none) and keeps its date, is freed from any statement (live until its new person's next one) and is
     * listed as its new person's newest claim. A SETTLED or VOID claim does not move.
     */
    @Transactional
    public Claim reassign(String sheet, String user, Long personId, Long id, Long toPersonId) {
        return reassign(sheet, user, personId, id, toPersonId, false);
    }

    /**
     * As {@link #reassign(String, String, Long, Long, Long)}; {@code toSame} lets a claim be moved
     * to the person it is already on (a bulk move selects claims of any person, the target's own included).
     */
    @Transactional
    public Claim reassign(String sheet, String user, Long personId, Long id, Long toPersonId, boolean toSame) {
        Claim claim = requireClaim(sheet, personId, id);
        if (!access.may(sheet, user, Action.reassign)) {
            throw new ClaimReassignException("A " + access.roleOf(sheet, user) + " may not move a claim on this sheet");
        }
        ClaimStatus status = claim.getStatus();
        if (status != ClaimStatus.DRAFT && !status.isOpen()) {
            throw new ClaimReassignException("Claim " + id + " is " + status + " and cannot move");
        }
        if (toPersonId == null || (!toSame && toPersonId.equals(personId))) {
            throw new ClaimReassignException("Choose another person to move the claim to");
        }
        Person from = requirePerson(sheet, personId);
        Person to = requirePerson(sheet, toPersonId);
        periods.requireOpen(sheet, claim.getDueBy());
        to.requireClaimable(claim.getDate());
        claim.reassign(to.getId());
        renumber(sheet, claim);
        claim.unbindFromStatement();
        claims.listAsNewest(claim.getId());
        record("CLAIM_REASSIGNED", sheet, user, to, claim, claim.getNumber(),
                " from=" + from.getName() + " to=" + to.getName());
        return claim;
    }

    /**
     * Moves every claim of one person to another on the sheet (a merge): each keeps its number and
     * date, keeps the figure a statement bound it to, and is listed after the other's claims in the order it was
     * added to its person.
     */
    @Transactional
    public Map<Long, Long> moveAll(String sheet, Long fromId, Long toId) {
        List<Claim> moving = new java.util.ArrayList<>(claims.findBySheetIdAndPersonId(sheet, fromId));
        moving.sort(java.util.Comparator.comparing(Claim::getListed, java.util.Comparator.nullsFirst(java.util.Comparator.naturalOrder()))
                .thenComparing(Claim::getId));
        Map<Long, Long> listedBefore = new java.util.LinkedHashMap<>();
        for (Claim claim : moving) {
            listedBefore.put(claim.getId(), claim.getListed());
            claim.reassign(toId); // a figure a statement bound it to stays bound
        }
        claims.flush();
        for (Claim claim : moving) {
            claims.listAsNewest(claim.getId());
        }
        return listedBefore;
    }

    /**
     * Moves claims a merge moved back to the person they came from (a merge undone): each claim still
     * with the person merged into goes back as it is now, listed where it was before the merge.
     */
    @Transactional
    public void moveBack(String sheet, Map<Long, Long> listedBefore, Long fromId, Long toId) {
        for (Claim claim : claims.findBySheetIdAndPersonId(sheet, fromId)) {
            if (listedBefore.containsKey(claim.getId())) {
                claim.reassign(toId);
            }
        }
        claims.flush();
        listedBefore.forEach((id, listed) -> {
            if (listed != null) {
                claims.setListed(id, listed);
            }
        });
    }

    /**
     * Carries every claim of a person to a person on another sheet (a transfer): each arrives as
     * {@link Claim#copyTo} makes it, keeping the figure a statement bound it to, with its status log, listed in the order it was listed before.
     * Each claim that had a number takes the next number of the other sheet (its sheet-wide
     * sequence, or its period's when that sheet numbers by period), in the order the claims were
     * opened: by the sheet's today when each was opened, then by the order they were added. The
     * originals, their logs and comments are removed from the sheet they leave; a place they held in
     * a numbering series there is retired, never given out again.
     */
    @Transactional
    public void transferAll(String fromSheet, Long fromId, String toSheet, Long toId) {
        List<Claim> moving = new java.util.ArrayList<>(claims.findBySheetIdAndPersonId(fromSheet, fromId));
        moving.sort(java.util.Comparator.comparing(Claim::getListed,
                java.util.Comparator.nullsFirst(java.util.Comparator.naturalOrder())).thenComparing(Claim::getId));
        Map<Long, Claim> copies = new java.util.HashMap<>();
        Map<Long, LocalDate> openedOn = new java.util.HashMap<>();
        for (Claim claim : moving) {
            List<ClaimLogEntry> lines = log.findByClaimIdOrderByIdAsc(claim.getId());
            Claim moved = claim.copyTo(toSheet, toId);
            if (claim.isStated()) {
                // the figure a statement bound it to goes with it
                moved.bindToStatement(claim.getStatedDue());
            }
            moved.markAdded(claims.nextAddedSeq());
            Claim copy = claims.saveAndFlush(moved);
            claims.listAsNewest(copy.getId());
            for (ClaimLogEntry line : lines) {
                log.save(new ClaimLogEntry(toSheet, copy.getId(), line.getStatus(), line.getBy(), line.getOn(),
                        line.getDue()));
            }
            copies.put(claim.getId(), copy);
            openedOn.put(claim.getId(), lines.stream().filter(l -> l.getStatus() == ClaimStatus.OPEN)
                    .map(ClaimLogEntry::getOn).findFirst().orElse(claim.getDate()));
        }
        log.flush();
        noteTagsOf(toSheet, copies.values());

        List<Claim> numbered = moving.stream().filter(c -> c.getNumber() != null)
                .sorted(java.util.Comparator.comparing((Claim c) -> openedOn.get(c.getId()))
                        .thenComparing(Claim::getId))
                .toList();
        if (!numbered.isEmpty()) {
            sheets.lock(toSheet);
        }
        for (Claim claim : numbered) {
            Claim copy = copies.get(claim.getId());
            if (sheets.numbersByPeriod(toSheet)) {
                numberInPeriod(toSheet, copy, PeriodService.of(periods.list(toSheet), copy.getDueBy()));
            } else {
                numberInFiscalYear(toSheet, copy);
            }
            claims.flush();
        }

        for (Claim claim : moving) {
            if (claim.getNumberSeries() != null && claim.getNumberSeq() != null) {
                retired.save(new RetiredNumber(fromSheet, claim.getNumberSeries(), claim.getNumberSeq()));
            }
            log.deleteAll(log.findByClaimIdOrderByIdAsc(claim.getId()));
            comments.deleteAll(comments.findByClaimIdOrderByIdAsc(claim.getId()));
        }
        log.flush();
        comments.flush();
        claims.deleteAll(moving);
        claims.flush();
    }

    /**
     * Copies every claim of the sheet to its clone, each to the copy of its person ({@code people}:
     * person id on this sheet to person id on the clone, in list order). Claims are added person by
     * person, each person's oldest first, with their status, frozen figures, dates, notes, references,
     * tags and logs; no statement binds them. The numbered ones are numbered afresh by the clone's
     * own numbering, in the order the originals were opened: by the sheet's today when each was
     * opened, then by the order they were added. The clone's row is locked by the caller.
     */
    @Transactional
    public void cloneAll(String fromSheet, String toSheet, Map<Long, Long> people) {
        List<Claim> originals = new java.util.ArrayList<>();
        List<Claim> copies = new java.util.ArrayList<>();
        Map<Claim, LocalDate> openedOn = new java.util.IdentityHashMap<>();
        for (Map.Entry<Long, Long> person : people.entrySet()) {
            List<Claim> own = new java.util.ArrayList<>(claims.findBySheetIdAndPersonId(fromSheet, person.getKey()));
            own.sort(java.util.Comparator.comparing(Claim::getListed,
                    java.util.Comparator.nullsFirst(java.util.Comparator.naturalOrder())).thenComparing(Claim::getId));
            for (Claim claim : own) {
                List<ClaimLogEntry> lines = log.findByClaimIdOrderByIdAsc(claim.getId());
                Claim cloned = claim.cloneTo(toSheet, person.getValue());
                cloned.markAdded(claims.nextAddedSeq());
                Claim copy = claims.saveAndFlush(cloned);
                claims.listAsNewest(copy.getId());
                for (ClaimLogEntry line : lines) {
                    log.save(new ClaimLogEntry(toSheet, copy.getId(), line.getStatus(), line.getBy(), line.getOn(),
                            line.getDue()));
                }
                originals.add(claim);
                copies.add(copy);
                openedOn.put(copy, lines.stream().filter(l -> l.getStatus() == ClaimStatus.OPEN)
                        .map(ClaimLogEntry::getOn).findFirst().orElse(claim.getDate()));
            }
        }
        log.flush();

        Map<String, String> numbers = new java.util.HashMap<>();
        List<Integer> numbered = new java.util.ArrayList<>();
        for (int i = 0; i < originals.size(); i++) {
            if (originals.get(i).getNumber() != null) {
                numbered.add(i);
            }
        }
        numbered.sort(java.util.Comparator.comparing((Integer i) -> openedOn.get(copies.get(i)))
                .thenComparing(i -> copies.get(i).getId()));
        for (int i : numbered) {
            Claim copy = copies.get(i);
            if (sheets.numbersByPeriod(toSheet)) {
                numberInPeriod(toSheet, copy, PeriodService.of(periods.list(toSheet), copy.getDueBy()));
            } else {
                numberInFiscalYear(toSheet, copy);
            }
            claims.flush();
            numbers.put(originals.get(i).getNumber(), copy.getNumber());
        }
        for (Claim copy : copies) {
            copy.renumberLinks(numbers);
        }
        claims.flush();
    }

    private void noteTagsOf(String sheet, java.util.Collection<Claim> list) {
        for (Claim c : list) {
            noteTags(sheet, c);
        }
    }

    /**
     * The claim's due as shown: an OPEN or PENDING stated claim shows its stated
     * due as is (late charge and floor included), else today's rates raised to the floor, plus the late charge
     * on that floored figure while it is open and overdue. A correction has neither floor nor late charge. Rounding follows the
     * policy date by the claim's date (a correction's by the date of the claim it corrects).
     */
    private BigDecimal shownDue(String sheet, Person person, Claim claim) {
        RoundingMode mode = DueService.rounding(sheets.settings(sheet), roundsBy(sheet, claim), sheets.policyDate(sheet));
        BigDecimal live = DueService.due(claim.getAmount(),
                rates.rates(sheet).on(person.gradeOn(claim.getDate()), claim.getDate(), claim.getAddedSeq()), mode);
        BigDecimal figure = claim.isBound() ? claim.getStatedDue() : live;
        if (claim.isCorrection() || claim.isBound()) {
            return figure; // a statement binds the due as shown, late charge and floor included
        }
        BigDecimal floored = DueService.floored(figure, sheets.floor(sheet, claim.getDate()));
        return claim.getStatus().isOpen() && !claim.isDeferredOn(sheets.today(sheet)) && !claim.isWaived()
                ? DueService.withLateCharge(floored, sheets.settings(sheet)::latePctOn,
                        lateFrom(sheet, person, claim), sheets.today(sheet), mode)
                : floored;
    }

    /** The claim's due as if it were OPEN and bound by no statement: today's rates raised to the floor,
     *  plus the late charge on that floored figure when overdue today. A correction has neither floor nor late charge. */
    private BigDecimal openUnboundDue(String sheet, Person person, Claim claim) {
        RoundingMode mode = DueService.rounding(sheets.settings(sheet), roundsBy(sheet, claim), sheets.policyDate(sheet));
        BigDecimal live = DueService.due(claim.getAmount(),
                rates.rates(sheet).on(person.gradeOn(claim.getDate()), claim.getDate(), claim.getAddedSeq()), mode);
        if (claim.isCorrection()) {
            return live;
        }
        BigDecimal floored = DueService.floored(live, sheets.floor(sheet, claim.getDate()));
        return claim.isWaived() ? floored : DueService.withLateCharge(floored, sheets.settings(sheet)::latePctOn,
                lateFrom(sheet, person, claim), sheets.today(sheet), mode);
    }

    /** The date the claim's lateness counts from: its due-by plus its grade's grace days in force on its date. */
    private LocalDate lateFrom(String sheet, Person person, Claim claim) {
        return sheets.settings(sheet).lateFrom(person.gradeOn(claim.getDate()), claim.getDate(), claim.getDueBy());
    }

    /** The date a claim rounds by: its own, or for a correction the date of the claim it corrects. */
    private LocalDate roundsBy(String sheet, Claim claim) {
        return claim.getCorrects() == null ? claim.getDate()
                : claims.findBySheetIdAndPersonId(sheet, claim.getPersonId()).stream()
                        .filter(c -> claim.getCorrects().equals(c.getNumber())).map(Claim::getDate)
                        .findFirst().orElse(claim.getDate());
    }

    private static String figure(BigDecimal due) {
        return due == null ? "n/a" : due.setScale(2).toPlainString();
    }

    /** Writes the claim's current status to its log, by the user on the sheet's today, with its due
     *  as computed now (a settled claim's fixed due). */
    private void logStatus(String sheet, String user, Person person, Claim claim) {
        BigDecimal due = claim.getSettledDue() != null ? claim.getSettledDue() : shownDue(sheet, person, claim);
        log.save(new ClaimLogEntry(sheet, claim.getId(), claim.getStatus(), user.strip(), sheets.today(sheet), due));
    }

    private static String dueField(Claim claim) {
        return " due=" + (claim.getSettledDue() == null ? "n/a" : claim.getSettledDue().toPlainString());
    }

    private Claim requireClaim(String sheet, Long personId, Long id) {
        return claims.findByIdAndSheetIdAndPersonId(id, sheet, personId)
                .orElseThrow(() -> new ClaimNotFoundException(sheet, personId, id));
    }

    /** A negative amount must name, by number, a SETTLED claim of the same person; only a negative amount may name one. */
    private void requireCorrection(String sheet, Long personId, BigDecimal amount, String corrects, Long self) {
        if (amount.signum() >= 0) {
            if (corrects != null) {
                throw new ClaimCorrectionException("Only a negative amount corrects a claim");
            }
            return;
        }
        if (corrects == null
                || !claims.existsBySheetIdAndPersonIdAndNumberAndStatus(sheet, personId, corrects, ClaimStatus.SETTLED)) {
            throw new ClaimCorrectionException("A negative amount must name a settled claim of the same person");
        }
        // A correction may not exceed what remains of its target: the target's amount less the
        // corrections already made against it (VOID and DELETED ones left out).
        List<Claim> mine = claims.findBySheetIdAndPersonId(sheet, personId);
        BigDecimal remaining = mine.stream()
                .filter(c -> c.getStatus() == ClaimStatus.SETTLED && corrects.equals(c.getNumber()))
                .map(Claim::getAmount).findFirst().orElse(BigDecimal.ZERO);
        for (Claim c : mine) {
            if (corrects.equals(c.getCorrects()) && !c.getId().equals(self)
                    && c.getStatus() != ClaimStatus.VOID && c.getStatus() != ClaimStatus.DELETED) {
                remaining = remaining.add(c.getAmount());
            }
        }
        if (amount.negate().compareTo(remaining) > 0) {
            throw new ClaimCorrectionException("A correction may not exceed what remains of the claim it corrects ("
                    + remaining.max(BigDecimal.ZERO).toPlainString() + ")");
        }
    }

    private void record(String event, String sheet, String user, Person person, Claim claim) {
        record(event, sheet, user, person, claim, claim.getNumber(), "");
    }

    /** Every tag ever used on the sheet's claims, in order. */
    @Transactional(readOnly = true)
    public List<String> tagsUsed(String sheet) {
        return tagsUsed.findBySheetIdOrderByTagAsc(sheet).stream().map(SheetTag::getTag).toList();
    }

    /** Keeps the claim's tags among the tags ever used on the sheet. */
    private void noteTags(String sheet, Claim claim) {
        for (String tag : claim.getTags()) {
            if (!tagsUsed.existsBySheetIdAndTag(sheet, tag)) {
                tagsUsed.saveAndFlush(new SheetTag(sheet, tag));
            }
        }
    }

    /** Writes the claim's audit line, ending with number=<number> when the claim has (or had) one. */
    private void record(String event, String sheet, String user, Person person, Claim claim, String number,
            String extra) {
        audit.recordOnCommit(event + " sheet=" + sheet + " by=" + user.strip() + " person=" + person.getName()
                + " amount=" + claim.getAmount().setScale(2).toPlainString() + " date=" + claim.getDate()
                + (number != null ? " number=" + number : "") + extra);
    }

    /**
     * Re-fixes the due-by of every claim on the sheet that is neither SETTLED nor VOID and whose due-by
     * is on or after the newly added holiday: worked out again from its date, with the terms it was
     * fixed with, over the sheet's holidays as they stand now. Called once the holiday is stored.
     */
    @Transactional
    public void refixDueBys(String sheet, LocalDate holiday) {
        Set<LocalDate> off = new HashSet<>(holidays.list(sheet));
        for (Claim c : claims.listNewestFirst(sheet)) {
            if (c.getStatus() == ClaimStatus.SETTLED || c.getStatus() == ClaimStatus.VOID
                    || c.getStatus() == ClaimStatus.DELETED || c.isDueBySet() || c.getDueBy().isBefore(holiday)) {
                continue;
            }
            int terms = c.getTerms() != null ? c.getTerms() : termsBetween(c.getDate(), c.getDueBy(), off, holiday);
            c.refixDueBy(HolidayService.businessDaysAfter(c.getDate(), terms, off), terms);
        }
        claims.flush();
    }

    /** The business days after {@code date} up to and including {@code dueBy}, not counting the new holiday as off. */
    private static int termsBetween(LocalDate date, LocalDate dueBy, Set<LocalDate> off, LocalDate holiday) {
        Set<LocalDate> before = new HashSet<>(off);
        before.remove(holiday);
        int terms = 0;
        for (LocalDate d = date.plusDays(1); !d.isAfter(dueBy); d = d.plusDays(1)) {
            if (HolidayService.isBusinessDay(d, before)) {
                terms++;
            }
        }
        return terms;
    }

    /**
     * The terms (business days) fixing the due-by of a claim of the person created now: the person's own
     * terms in force on the sheet's today, else those of the grade they have that day in force that day,
     * else the sheet's in force that day.
     */
    private int termsFor(String sheet, Person person) {
        LocalDate on = sheets.today(sheet);
        Integer own = person.termsOn(on);
        return own != null ? own : sheets.terms(sheet, person.gradeOn(on), on);
    }

    private Person requirePerson(String sheet, Long personId) {
        return people.findByIdAndSheetId(personId, sheet)
                .orElseThrow(() -> new PersonNotFoundException(sheet, personId));
    }
}
