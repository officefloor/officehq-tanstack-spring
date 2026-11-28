package net.officefloor.hq.app.claim;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.holiday.HolidayService;
import net.officefloor.hq.app.period.PeriodService;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.person.WatchService;
import net.officefloor.hq.app.rate.RateService;
import net.officefloor.hq.app.role.Role;
import net.officefloor.hq.app.role.RoleService;
import net.officefloor.hq.app.sheet.SheetService;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.voidreason.VoidReasonService;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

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
    private final SheetTagRepository tags;
    private final VoidReasonService voidReasons;
    private final ClaimCommentRepository comments;
    private final ClaimLineRepository lines;

    public ClaimService(ClaimRepository claims, PersonRepository people, RateService rates, SheetService sheets,
            Audit audit, RollupService rollup, PeriodService periods, RoleService roles, ClaimLogRepository log,
            WatchService watches, HolidayService holidays, SheetTagRepository tags,
            VoidReasonService voidReasons, ClaimCommentRepository comments, ClaimLineRepository lines) {
        this.lines = lines;
        this.comments = comments;
        this.voidReasons = voidReasons;
        this.tags = tags;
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

    /** Every claim's status log on a sheet: each claim's lines, oldest first, by claim id. */
    @Transactional(readOnly = true)
    public Map<Long, List<ClaimLogEntry>> logs(String sheetId) {
        Map<Long, List<ClaimLogEntry>> byClaim = new HashMap<>();
        for (ClaimLogEntry e : log.findBySheetIdOrderByIdAsc(sheetId)) {
            byClaim.computeIfAbsent(e.getClaimId(), k -> new ArrayList<>()).add(e);
        }
        return byClaim;
    }

    /** A claim's status log, oldest first. */
    @Transactional(readOnly = true)
    public List<ClaimLogEntry> log(String sheetId, Long claimId) {
        return log.findBySheetIdAndClaimIdOrderByIdAsc(sheetId, claimId);
    }

    /** Every claim's comments on a sheet: each claim's comments, oldest first, by claim id. */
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
    public List<ClaimComment> comments(String sheetId, Long claimId) {
        return comments.findBySheetIdAndClaimIdOrderByIdAsc(sheetId, claimId);
    }

    /**
     * Comment a claim (in any status): kept with who wrote it and the sheet's today, and written as
     * COMMENT_ADDED ending text=. Refused (400) for a blank comment.
     */
    @Transactional
    public Claim comment(String sheetId, Long id, String text, String by) {
        String t = text == null ? "" : text.trim();
        if (t.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a comment cannot be empty");
        }
        Claim claim = claims.findWithLockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        comments.save(new ClaimComment(sheetId, claim.getId(), by, sheets.today(sheetId), t));
        auditClaim("COMMENT_ADDED", sheetId, by, person, claim, claim.getNumber(), "text", t);
        return claim;
    }

    /** Every claim's lines on a sheet: each claim's lines, in the order added, by claim id. */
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
    public List<ClaimLine> lines(String sheetId, Long claimId) {
        return lines.findBySheetIdAndClaimIdOrderByIdAsc(sheetId, claimId);
    }

    /**
     * Add a line to a DRAFT claim: a label (not blank), a quantity (at least 1) and a unit amount (two
     * decimals, not negative). The claim's amount becomes its lines' quantities times unit amounts added
     * up, and the user counts as having edited it; written as CLAIM_LINE_ADDED with the new amount, ending
     * label= qty= unit=. Refused (400) for a blank label or a quantity below 1, and (409) for a claim that
     * is not a DRAFT, dated (by its due-by) in a closed period, or whose editor another user holds open.
     */
    @Transactional
    public Claim addLine(String sheetId, Long id, String label, int qty, BigDecimal unit, String by) {
        String l = label == null ? "" : label.trim();
        if (l.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a line needs a label");
        }
        if (qty < 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a line's quantity is at least 1");
        }
        if (unit == null || unit.signum() < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a line's unit amount cannot be negative");
        }
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Claim claim = claims.findWithLockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        if (claim.getStatus() != ClaimStatus.DRAFT) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a " + claim.getStatus() + " claim takes no lines; only a DRAFT does");
        }
        periods.requireOpenOn(sheetId, claim.getPeriodDate());
        requireNotLockedAgainst(claim, by);
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        lines.saveAndFlush(new ClaimLine(sheetId, claim.getId(), l, qty, unit.setScale(2)));
        claim.setAmount(linesTotal(sheetId, claim.getId()));
        claim.setEditedBy(by);
        Claim saved = claims.saveAndFlush(claim);
        auditClaim("CLAIM_LINE_ADDED", sheetId, by, person, claim, claim.getNumber(),
                "label", l, "qty", qty, "unit", unit.setScale(2).toPlainString());
        rollup.report(sheetId, by, before);
        return saved;
    }

    /** A claim's lines' quantities times unit amounts added up; null when it has no lines. */
    private BigDecimal linesTotal(String sheetId, Long claimId) {
        List<ClaimLine> of = lines.findBySheetIdAndClaimIdOrderByIdAsc(sheetId, claimId);
        if (of.isEmpty()) {
            return null;
        }
        return of.stream().map(ClaimLine::total).reduce(BigDecimal.ZERO.setScale(2), BigDecimal::add);
    }

    /** Log the status a claim has just taken: by whom, on the sheet's today, with its due as computed now. */
    private void logStatus(String sheetId, Person person, Claim claim, String by) {
        log.save(new ClaimLogEntry(sheetId, claim.getId(), claim.getStatus(), by, sheets.today(sheetId),
                rollup.dueShown(sheetId, person, claim)));
    }

    /** Every claim on a sheet, newest first. */
    @Transactional(readOnly = true)
    public List<Claim> list(String sheetId) {
        return claims.findListedBySheetId(sheetId);
    }

    /**
     * A steward moves a DRAFT, OPEN or PENDING claim to another person on the sheet. The claim keeps its
     * date and, if it has a number, takes the next one of the sequence it is numbered in (its old number
     * is never used again; a draft gets none), loses any figure a statement bound it to (it is live again until its new person's
     * next statement) and is listed as its new person's newest claim. Refused (409) for a user who is not
     * a steward, a SETTLED or VOID claim, the claim's own person, a claim dated in a closed period or
     * after the new person retired, and a correction the new person has no settled claim for.
     */
    @Transactional
    public Claim reassign(String sheetId, Long id, Long toPersonId, String by) {
        return reassign(sheetId, id, toPersonId, by, false);
    }

    /**
     * Move a claim as above; a bulk move ({@code bulk}) also moves a claim already its new person's,
     * listing it as their newest, rather than refusing it.
     */
    @Transactional
    public Claim reassign(String sheetId, Long id, Long toPersonId, String by, boolean bulk) {
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Claim claim = claims.findWithLockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        roles.require(sheetId, by, "reassign", HttpStatus.CONFLICT, "your role may not move a claim");
        ClaimStatus status = claim.getStatus();
        if (status != ClaimStatus.DRAFT && !status.isOpen()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a " + status + " claim cannot move");
        }
        Person from = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        Person to = people.findByIdAndSheetId(toPersonId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "no such person on the sheet"));
        if (!bulk && from.getId().equals(to.getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the claim is already " + to.getName() + "'s");
        }
        periods.requireOpenOn(sheetId, claim.getPeriodDate());
        requireNotAfterRetirement(to, claim.getDate());
        // a correction moves as it is, still naming the claim it corrects (checked when added or edited)
        Long top = claims.maxListRank(sheetId);
        claim.moveTo(to.getId(), (top == null ? 0 : top) + 1);
        claim.unbind();
        // a numbered claim takes the next number of the sequence it is numbered in; its old one is never reused
        if (claim.getNumber() != null) {
            claim.setNumber(nextNumber(sheetId, claim.getPeriodDate()));
        }
        Claim saved = claims.saveAndFlush(claim);
        auditClaim("CLAIM_REASSIGNED", sheetId, by, to, claim, claim.getNumber(),
                "from", from.getName(), "to", to.getName());
        rollup.report(sheetId, by, before);
        return saved;
    }

    /**
     * The terms (days) for a person's claim created now: those in force on the sheet's today (the day the
     * claim is created, whatever its date) — the person's own then, else their grade's then (the grade
     * they had that day), else the sheet's then.
     */
    private int termsFor(String sheetId, Person person) {
        LocalDate on = sheets.today(sheetId);
        Integer own = person.termsOn(on);
        return own != null ? own : sheets.termsFor(sheetId, person.gradeOn(on), on);
    }

    /**
     * Refuse opening a claim whose period caps each person's open claims when its person already has
     * that many OPEN or PENDING claims in the period. The person row is locked meanwhile, so two users
     * opening at once cannot both pass the cap.
     */
    private void requireUnderCap(String sheetId, Claim claim) {
        periods.periodOn(sheetId, claim.getPeriodDate()).filter(p -> p.getCap() != null).ifPresent(p -> {
            people.findForUpdate(claim.getPersonId());
            long open = claims.findBySheetIdAndPersonIdOrderByIdDesc(sheetId, claim.getPersonId()).stream()
                    .filter(c -> !c.getId().equals(claim.getId()))
                    .filter(c -> c.getStatus().isOpen())
                    .filter(c -> p.contains(c.getPeriodDate()))
                    .count();
            if (open >= p.getCap()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "the person already has " + p.getCap() + " open claims in period " + p.getName());
            }
        });
    }

    /**
     * The due-by a person's claim dated on a date is fixed with now: the terms-th business day after its
     * date, with the terms in force on the sheet's today, skipping weekends and the holidays on the sheet now.
     */
    private LocalDate dueByFor(String sheetId, Person person, LocalDate on) {
        return holidays.businessDaysAfter(sheetId, on, termsFor(sheetId, person));
    }

    /** Add a claim (not a correction) to a person; a missing date takes the sheet's entry date, else its today. */
    @Transactional
    public Claim add(String sheetId, Long personId, BigDecimal amount, LocalDate date, String note, String by) {
        return add(sheetId, personId, amount, date, note, null, by);
    }

    /**
     * Add a claim to a person; a missing date takes the sheet's entry date, else its today. A negative amount is a correction:
     * it must name, by number, a SETTLED claim of the same person ({@code corrects}); else it is refused.
     */
    @Transactional
    public Claim add(String sheetId, Long personId, BigDecimal amount, LocalDate date, String note, String corrects,
            String by) {
        return add(sheetId, personId, amount, date, note, corrects, null, by);
    }

    /**
     * Add a claim to a person, as above, with an external reference (none: no reference); a reference
     * already used on the sheet, without regard to case, is refused (409).
     */
    @Transactional
    public Claim add(String sheetId, Long personId, BigDecimal amount, LocalDate date, String note, String corrects,
            String ref, String by) {
        return add(sheetId, personId, amount, date, note, corrects, ref, null, by);
    }

    /**
     * Add a claim to a person, as above, with tags (lower-case, sorted, comma separated; none: no tags);
     * each tag is kept as used on the sheet.
     */
    @Transactional
    public Claim add(String sheetId, Long personId, BigDecimal amount, LocalDate date, String note, String corrects,
            String ref, String claimTags, String by) {
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Person person = people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        LocalDate on = date != null ? date : sheets.entryDefault(sheetId);
        // the claim belongs to the period of the due-by it would be fixed with: the terms-th business day after its date
        LocalDate dueBy = dueByFor(sheetId, person, on);
        periods.requireOpenOn(sheetId, dueBy);
        requireNotAfterRetirement(person, on);
        requireCorrects(sheetId, personId, amount, corrects, null);
        requireRefUnused(sheetId, ref, null);
        Claim claim = new Claim(sheetId, personId, amount, on, note);
        claim.setCorrects(corrects);
        claim.setRef(ref);
        claim.setTags(claimTags);
        claim.setDueBy(dueBy);
        claim.setDueTerms(termsFor(sheetId, person));
        claim.setLateEntry(periods.softClosedOn(sheetId, dueBy));
        Claim saved = listNewest(sheetId, claim);
        logStatus(sheetId, person, saved, by);
        String shown = amount.setScale(2, RoundingMode.UNNECESSARY).toPlainString();
        useTags(sheetId, claimTags);
        List<Object> fields = new ArrayList<>(List.of("person", person.getName(), "amount", shown, "date", on));
        if (ref != null) {
            fields.addAll(List.of("ref", ref));
        }
        if (claimTags != null) {
            fields.addAll(List.of("tags", claimTags));
        }
        audit.change("CLAIM_ADDED", sheetId, by, fields.toArray());
        if (saved.isLateEntry()) {
            audit.change("LATE_ENTRY", sheetId, by, "person", person.getName(), "amount", shown, "date", on);
        }
        rollup.report(sheetId, by, before);
        return saved;
    }

    /**
     * Save a new claim listed as the sheet's newest: a claim moved by a merge or a move may rank above
     * the ids given so far, so a new claim that would rank at or below it takes the next rank.
     */
    private Claim listNewest(String sheetId, Claim claim) {
        Long top = claims.maxListRank(sheetId);
        Claim saved = claims.saveAndFlush(claim);
        if (top != null && top >= saved.getId()) {
            saved.moveTo(saved.getPersonId(), top + 1);
            saved = claims.saveAndFlush(saved);
        }
        return saved;
    }

    /** Keep each of a claim's tags (comma separated; none: no tags) as used on the sheet. */
    public void useTags(String sheetId, String claimTags) {
        if (claimTags == null) {
            return;
        }
        for (String tag : claimTags.split(",")) {
            if (!tags.existsBySheetIdAndTag(sheetId, tag)) {
                tags.saveAndFlush(new SheetTag(sheetId, tag));
            }
        }
    }

    /** Every tag ever used on a sheet, sorted. */
    @Transactional(readOnly = true)
    public List<String> tags(String sheetId) {
        return tags.findBySheetIdOrderByTagAsc(sheetId).stream().map(SheetTag::getTag).toList();
    }

    /** Refuse a reference already used on the sheet (by a claim other than {@code exceptId}), regardless of case. */
    private void requireRefUnused(String sheetId, String ref, Long exceptId) {
        if (ref != null && claims.refUsed(sheetId, ref, exceptId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the reference " + ref + " is already used on the sheet");
        }
    }

    /** Refuse a change to a claim whose editor another user holds open. */
    private static void requireNotLockedAgainst(Claim claim, String by) {
        if (claim.isLockedAgainst(by)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "the claim is being edited by " + claim.getLockedBy());
        }
    }

    /**
     * Open a claim's editor for a user: the claim is locked for every other user until the editor is
     * saved or cancelled, or the sheet's today changes. Refused (409), taking no lock, for a claim that
     * cannot be edited (not a DRAFT, or dated in a closed period) and for a claim another user holds
     * open. Opening it releases any other editor the user holds open on the same person's claims.
     */
    @Transactional
    public Claim lock(String sheetId, Long id, String by) {
        Claim claim = claims.findWithLockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        if (claim.getStatus() != ClaimStatus.DRAFT) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a " + claim.getStatus() + " claim cannot be edited; only a DRAFT can");
        }
        periods.requireOpenOn(sheetId, claim.getPeriodDate());
        requireNotLockedAgainst(claim, by);
        for (Claim other : claims.findBySheetIdAndPersonIdOrderByIdDesc(sheetId, claim.getPersonId())) {
            if (!other.getId().equals(claim.getId()) && by.equals(other.getLockedBy())) {
                other.setLockedBy(null);
            }
        }
        claim.setLockedBy(by);
        return claims.saveAndFlush(claim);
    }

    /** Cancel a claim's editor: the lock the user holds on it is released (a lock of another user stays). */
    @Transactional
    public Claim unlock(String sheetId, Long id, String by) {
        Claim claim = claims.findWithLockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        if (by.equals(claim.getLockedBy())) {
            claim.setLockedBy(null);
            return claims.saveAndFlush(claim);
        }
        return claim;
    }

    /** A change of the sheet's today releases every claim editor held open on it. */
    @EventListener
    @Transactional
    public void unlockOnTodayChange(SheetService.TodayChanged changed) {
        claims.unlockAll(changed.sheetId());
    }

    /**
     * Change a DRAFT claim's amount, date and note; a missing date takes the sheet's today. A claim
     * that is no longer a draft cannot be edited (409): to change an open claim, void it and add a new one.
     */
    @Transactional
    public Claim edit(String sheetId, Long id, BigDecimal amount, LocalDate date, String note, String corrects,
            String ref, String claimTags, String by) {
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        if (claim.getStatus() != ClaimStatus.DRAFT) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a " + claim.getStatus() + " claim cannot be edited; only a DRAFT can");
        }
        requireNotLockedAgainst(claim, by);
        LocalDate on = date != null ? date : sheets.today(sheetId);
        // the claim's period is that of its due-by, which an edit leaves as it is
        periods.requireOpenOn(sheetId, claim.getPeriodDate());
        requireNotAfterRetirement(people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person")), on);
        requireCorrects(sheetId, claim.getPersonId(), amount, corrects, claim.getId());
        requireRefUnused(sheetId, ref, claim.getId());
        // a claim with lines takes its amount from them: another amount is refused
        BigDecimal fromLines = linesTotal(sheetId, claim.getId());
        if (fromLines != null && fromLines.compareTo(amount) != 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "the claim's amount is its lines' total, " + fromLines.toPlainString());
        }
        claim.setAmount(amount);
        claim.setCorrects(corrects);
        claim.setRef(ref);
        claim.setTags(claimTags);
        claim.setDate(on);
        claim.setNote(note);
        claim.setLockedBy(null);
        claim.setEditedBy(by);
        Claim saved = claims.saveAndFlush(claim);
        useTags(sheetId, claimTags);
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        auditClaim("CLAIM_EDITED", sheetId, by, person, claim, claim.getNumber());
        rollup.report(sheetId, by, before);
        return saved;
    }

    /**
     * Move a claim to a new status (OPEN, SETTLED or VOID); a move the claim's status does not allow
     * is refused (409) and changes nothing. Only a DRAFT is opened and only an OPEN claim is settled
     * (a PENDING one is approved or rejected instead); a DRAFT, OPEN or PENDING claim may be voided, and a
     * SETTLED one by a steward within 7 days of its settlement (its frozen figure reversed). A
     * clerk settling a claim whose due is above the clerk limit makes it PENDING a steward's approval.
     */
    @Transactional
    public Claim changeStatus(String sheetId, Long id, ClaimStatus next, String by) {
        return changeStatus(sheetId, id, next, by, null);
    }

    /**
     * As {@link #changeStatus(String, Long, ClaimStatus, String)}, voiding with a reason: while the
     * sheet's list of void reasons is not empty a void needs one from it (409 otherwise), kept on the
     * claim and given at the end of its CLAIM_VOIDED line.
     */
    @Transactional
    public Claim changeStatus(String sheetId, Long id, ClaimStatus next, String by, String reason) {
        return changeStatus(sheetId, id, next, by, reason, false);
    }

    /**
     * As {@link #changeStatus(String, Long, ClaimStatus, String, String)}; when {@code judgedElsewhere}
     * the four-eyes rules and the proof rule have already been judged (on another claim) and are not
     * judged again on this one.
     */
    private Claim changeStatus(String sheetId, Long id, ClaimStatus next, String by, String reason,
            boolean judgedElsewhere) {
        return changeStatus(sheetId, id, next, by, reason, judgedElsewhere, null);
    }

    /**
     * The sheet's maximum of open claims per person (none: no maximum): opening is refused (409) when the
     * person already has that many OPEN or PENDING claims.
     */
    private void requireUnderMaxOpen(String sheetId, Person person) {
        Integer max = sheets.settings(sheetId).maxOpen();
        if (max == null) {
            return;
        }
        long open = claims.findBySheetIdAndPersonIdOrderByIdDesc(sheetId, person.getId()).stream()
                .filter(c -> c.getStatus() == ClaimStatus.OPEN || c.getStatus() == ClaimStatus.PENDING)
                .count();
        if (open >= max) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "the person already has " + open + " open claims (the most is " + max + ")");
        }
    }

    /** A claim's due as it stood at the end of a date (see {@link #dueThen}): whether it existed then, and its due. */
    public record DueThen(boolean existed, BigDecimal due) {
    }

    /**
     * The claim's due as the sheet stands within the caller's transaction (an as-of read puts the
     * sheet as it stood at the end of a date in place, that date as its today): whether the claim
     * was on the sheet, and its due then (null: n/a).
     */
    @Transactional
    public DueThen dueThen(String sheetId, Long id) {
        Claim claim = claims.findByIdAndSheetId(id, sheetId).orElse(null);
        if (claim == null || claim.getStatus() == ClaimStatus.DELETED) {
            return new DueThen(false, null);
        }
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId).orElse(null);
        if (person == null) {
            return new DueThen(false, null);
        }
        return new DueThen(true, dueNow(sheetId, person, claim));
    }

    /**
     * Settle an OPEN claim as of a date on or before the sheet's today, exactly as a settle does but
     * frozen at {@code due} — the claim's due as it stood at the end of that date (see
     * {@link #dueThen}) — and its CLAIM_SETTLED line ending with {@code on=<date>}. Refused (409) for
     * a date after the sheet's today.
     */
    @Transactional
    public Claim settleAsOf(String sheetId, Long id, String by, LocalDate on, BigDecimal due) {
        if (on.isAfter(sheets.today(sheetId))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the date is after the sheet's today");
        }
        return changeStatus(sheetId, id, ClaimStatus.SETTLED, by, null, false, new SettleAsOf(on, due));
    }

    /** A settle as of a date: the date, and the claim's due then. */
    private record SettleAsOf(LocalDate on, BigDecimal due) {
    }

    private Claim changeStatus(String sheetId, Long id, ClaimStatus next, String by, String reason,
            boolean judgedElsewhere, SettleAsOf asOf) {
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Claim claim = claims.findWithLockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        periods.requireOpenOn(sheetId, claim.getPeriodDate());
        boolean allowed = switch (next) {
            case OPEN -> claim.getStatus() == ClaimStatus.DRAFT;
            case SETTLED -> claim.getStatus() == ClaimStatus.OPEN;
            case VOID -> claim.getStatus().canMoveTo(ClaimStatus.VOID) || claim.getStatus() == ClaimStatus.SETTLED;
            case DRAFT, PENDING, DELETED, REVIEW -> false;
        };
        if (!allowed) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a " + claim.getStatus() + " claim cannot become " + next);
        }
        roles.require(sheetId, by, switch (next) {
            case OPEN -> "open";
            case SETTLED -> "settle";
            default -> "void";
        }, HttpStatus.CONFLICT, "your role may not " + next + " a claim");
        // voiding a SETTLED claim: a steward only, within 7 days of its settlement (by the sheet's today)
        boolean voidingSettled = next == ClaimStatus.VOID && claim.getStatus() == ClaimStatus.SETTLED;
        if (voidingSettled) {
            requireVoidableSettled(sheetId, claim, by);
        }
        String voidReason = next == ClaimStatus.VOID ? voidReasons.requireForVoid(sheetId, reason) : null;
        if (next == ClaimStatus.SETTLED && claim.isDeferredOn(sheets.today(sheetId))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "the claim is deferred until " + claim.getDeferredUntil());
        }
        if (next == ClaimStatus.SETTLED && !judgedElsewhere) {
            requireSettleFourEyes(claim, by);
        }
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        // the due the claim has now, while still OPEN (so with its late charge)
        BigDecimal due = next != ClaimStatus.SETTLED ? null
                : asOf != null ? asOf.due() : dueNow(sheetId, person, claim);
        if (next == ClaimStatus.SETTLED && !judgedElsewhere) {
            requireProofs(sheetId, person, claim, due);
        }
        if (next == ClaimStatus.OPEN && person.flaggedOn(sheets.today(sheetId))
                && roles.roleOf(sheetId, by) != Role.STEWARD) {
            // a flag in force: only a steward may open a claim of the person
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "the person is flagged (" + person.getFlagReason() + "): only a steward may open their claim");
        }
        if (next == ClaimStatus.OPEN) {
            BigDecimal openDue = dueNow(sheetId, person, claim);
            requireNote(sheetId, claim, openDue);
            requireUnderCap(sheetId, claim);
            requireUnderMaxOpen(sheetId, person);
            // a due above the review threshold in force on the claim's date: a steward reviews it first
            BigDecimal threshold = sheets.reviewThreshold(sheetId, claim.getDate());
            if (threshold != null && openDue != null && openDue.compareTo(threshold) > 0) {
                next = ClaimStatus.REVIEW;
            }
        }
        if (next == ClaimStatus.SETTLED && !withinClerkLimit(sheetId, by, person, claim, due)) {
            // above the clerk limit: the claim waits for a steward's approval, its figure live meanwhile
            next = ClaimStatus.PENDING;
        }
        // the number the claim has: given when it is settled (not while OPEN, PENDING or REVIEW), and kept
        // when it is voided (never reused) (within its period, by its due-by, when period numbering is in
        // force); a claim numbered already keeps its number
        String number = next == ClaimStatus.SETTLED && claim.getNumber() == null
                ? nextNumber(sheetId, claim.getPeriodDate()) : claim.getNumber();
        claim.setStatus(next);
        claim.setNumber(number);
        if (next == ClaimStatus.OPEN || next == ClaimStatus.REVIEW) {
            claim.setOpenedBy(by);
        }
        if (next == ClaimStatus.VOID) {
            claim.setVoidReason(voidReason);
        }
        if (next == ClaimStatus.SETTLED) {
            // settling fixes the due the claim has now: the figure its statement bound, else the one at
            // the rate in force on its date, with its late charge frozen in; with no figure it stays live
            claim.setSettledDue(due);
        }
        Claim saved = claims.saveAndFlush(claim);
        String event = switch (next) {
            case OPEN -> "CLAIM_OPENED";
            case REVIEW -> "CLAIM_REVIEW";
            case PENDING -> "CLAIM_PENDING";
            case SETTLED -> "CLAIM_SETTLED";
            case VOID -> "CLAIM_VOIDED";
            case DRAFT, DELETED -> throw new IllegalStateException("no move to " + next + " here");
        };
        logStatus(sheetId, person, saved, by);
        if (next == ClaimStatus.SETTLED) {
            if (asOf != null) {
                auditClaim(event, sheetId, by, person, claim, number, "due", shown(claim.getSettledDue()),
                        "on", asOf.on());
            } else {
                auditClaim(event, sheetId, by, person, claim, number, "due", shown(claim.getSettledDue()));
            }
            watches.notifyWatchers(sheetId, by, person, number);
        } else {
            List<Object> extra = new ArrayList<>();
            if (voidingSettled) {
                // the frozen figure leaves every total: the line says how much was reversed
                extra.addAll(List.of("reversed", shownDue(claim.getSettledDue())));
            }
            if (voidReason != null) {
                extra.addAll(List.of("reason", voidReason));
            }
            auditClaim(event, sheetId, by, person, claim, number, extra.toArray());
        }
        rollup.report(sheetId, by, before);
        return saved;
    }

    /**
     * A steward reviews a REVIEW claim: it becomes OPEN, still with no number until it is settled
     * (CLAIM_REVIEWED, then CLAIM_OPENED). Refused (409) for a claim that is not REVIEW, a user who is not a
     * steward, a claim dated in a closed period, and a claim the period's cap leaves no room for.
     */
    @Transactional
    public Claim review(String sheetId, Long id, String by) {
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Claim claim = claims.findWithLockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        if (claim.getStatus() != ClaimStatus.REVIEW) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a " + claim.getStatus() + " claim is not waiting for review");
        }
        if (roles.roleOf(sheetId, by) != Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "only a steward reviews a claim");
        }
        periods.requireOpenOn(sheetId, claim.getPeriodDate());
        requireUnderCap(sheetId, claim);
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        // a reviewed claim is OPEN, still with no number: it takes one when it is settled
        String number = claim.getNumber();
        claim.setStatus(ClaimStatus.OPEN);
        Claim saved = claims.saveAndFlush(claim);
        logStatus(sheetId, person, saved, by);
        auditClaim("CLAIM_REVIEWED", sheetId, by, person, claim, null);
        auditClaim("CLAIM_OPENED", sheetId, by, person, claim, number);
        rollup.report(sheetId, by, before);
        return saved;
    }

    /**
     * A steward assigns a REVIEW claim's review to a user (REVIEW_ASSIGNED, ending user=): the claim
     * shows them, and keeps them when it leaves REVIEW. Refused (400) for a blank user, (409) for a claim
     * that is not REVIEW and a user who is not a steward.
     */
    @Transactional
    public Claim assignReview(String sheetId, Long id, String user, String by) {
        String assignee = user == null ? "" : user.trim();
        if (assignee.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a user to assign the review to is required");
        }
        Claim claim = claims.findWithLockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        if (claim.getStatus() != ClaimStatus.REVIEW) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a " + claim.getStatus() + " claim is not waiting for review");
        }
        if (roles.roleOf(sheetId, by) != Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "only a steward assigns a review");
        }
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        claim.setReviewAssigned(assignee);
        Claim saved = claims.saveAndFlush(claim);
        auditClaim("REVIEW_ASSIGNED", sheetId, by, person, claim, null, "user", assignee);
        return saved;
    }

    /**
     * Delete a DRAFT claim: it becomes DELETED, counts nowhere and cannot be edited, opened or voided;
     * its log gains a DELETED line and CLAIM_DELETED is written. Refused (409) for a claim in any other
     * status, one dated (by its due-by) in a closed period, and one whose editor another user holds open.
     */
    @Transactional
    public Claim delete(String sheetId, Long id, String by) {
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Claim claim = claims.findWithLockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        if (claim.getStatus() != ClaimStatus.DRAFT) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a " + claim.getStatus() + " claim cannot be deleted; only a DRAFT can");
        }
        periods.requireOpenOn(sheetId, claim.getPeriodDate());
        requireNotLockedAgainst(claim, by);
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        claim.setStatus(ClaimStatus.DELETED);
        claim.setLockedBy(null);
        Claim saved = claims.saveAndFlush(claim);
        logStatus(sheetId, person, saved, by);
        auditClaim("CLAIM_DELETED", sheetId, by, person, claim, claim.getNumber());
        rollup.report(sheetId, by, before);
        return saved;
    }

    /**
     * Restore a DELETED claim to DRAFT, on the same sheet-today it was deleted: its log gains a DRAFT
     * line and CLAIM_RESTORED is written. Refused (409) for a claim that is not DELETED, one deleted on
     * an earlier sheet-today, and one dated (by its due-by) in a closed period.
     */
    @Transactional
    public Claim restore(String sheetId, Long id, String by) {
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Claim claim = claims.findWithLockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        if (claim.getStatus() != ClaimStatus.DELETED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a " + claim.getStatus() + " claim cannot be restored; only a DELETED one can");
        }
        List<ClaimLogEntry> entries = log.findBySheetIdAndClaimIdOrderByIdAsc(sheetId, claim.getId());
        ClaimLogEntry last = entries.isEmpty() ? null : entries.get(entries.size() - 1);
        LocalDate today = sheets.today(sheetId);
        if (last == null || last.getStatus() != ClaimStatus.DELETED || !last.getOn().equals(today)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a claim can be restored only on the day it was deleted");
        }
        periods.requireOpenOn(sheetId, claim.getPeriodDate());
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        claim.setStatus(ClaimStatus.DRAFT);
        Claim saved = claims.saveAndFlush(claim);
        logStatus(sheetId, person, saved, by);
        auditClaim("CLAIM_RESTORED", sheetId, by, person, claim, claim.getNumber());
        rollup.report(sheetId, by, before);
        return saved;
    }

    /**
     * Split an amount (more than 0.00, less than the claim's amount) off an OPEN claim: the claim keeps
     * the rest and loses any figure a statement bound it to; a new OPEN claim of the same person, date
     * and note takes the split-off amount (no number: it takes one when it is settled), opened by the user,
     * its due-by fixed now from the terms in force on its date, and shows the original's number (if any) as split-from. Refused (409)
     * for a claim that is not OPEN (a PENDING one too), a deferred claim, a claim dated in a closed
     * period, an amount out of range, and a user whose role may not open a claim.
     */
    @Transactional
    public Claim split(String sheetId, Long id, BigDecimal amount, String by) {
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Claim claim = claims.findWithLockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        if (claim.getStatus() != ClaimStatus.OPEN) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a " + claim.getStatus() + " claim cannot be split; only an OPEN one can");
        }
        if (claim.isDeferredOn(sheets.today(sheetId))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a deferred claim cannot be split");
        }
        periods.requireOpenOn(sheetId, claim.getPeriodDate());
        roles.require(sheetId, by, "open", HttpStatus.CONFLICT, "your role may not open a claim");
        if (amount.signum() <= 0 || amount.compareTo(claim.getAmount()) >= 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "the amount split off is more than 0.00 and less than the claim's amount");
        }
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        claim.setAmount(claim.getAmount().subtract(amount));
        claim.unbind();
        claims.saveAndFlush(claim);
        LocalDate partDueBy = dueByFor(sheetId, person, claim.getDate());
        // the new claim is OPEN, so has no number until it is settled
        String number = null;
        Claim part = new Claim(sheetId, person.getId(), amount, claim.getDate(), claim.getNote());
        part.setStatus(ClaimStatus.OPEN);
        part.setOpenedBy(by);
        part.setSplitFrom(claim.getNumber());
        part.setTags(claim.getTags());
        part.setDueBy(partDueBy);
        part.setDueTerms(termsFor(sheetId, person));
        // a late entry when a soft-closed period takes it, by its own due-by (the refusals above judge the original alone)
        part.setLateEntry(periods.softClosedOn(sheetId, partDueBy));
        Claim saved = listNewest(sheetId, part);
        logStatus(sheetId, person, saved, by);
        auditClaim("CLAIM_SPLIT", sheetId, by, person, claim, claim.getNumber(), "into", "");
        auditClaim("CLAIM_OPENED", sheetId, by, person, saved, number);
        rollup.report(sheetId, by, before);
        return saved;
    }

    /** The four-eyes rules of a settle: neither the user who opened a claim nor who last edited it settles it (409). */
    private void requireSettleFourEyes(Claim claim, String by) {
        if (by.equals(claim.getOpenedBy())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the user who opened a claim cannot settle it");
        }
        if (by.equals(claim.getEditedBy())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the user who last edited a claim cannot settle it");
        }
    }

    /**
     * Part-settle an OPEN claim: the amount is split off it exactly as {@link #split} does, and the new
     * claim is settled at once by the user exactly as a settle does (PENDING when above the clerk
     * limit). The four-eyes rules and the proof rule are judged on the original claim, as it is before
     * the split (the new claim's opener is the user, who may still part-settle). A split or a settle
     * that would be refused refuses the whole action (409) and changes nothing. Returns the new claim.
     */
    @Transactional
    public Claim settlePart(String sheetId, Long id, BigDecimal amount, String by) {
        Claim claim = claims.findWithLockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        if (claim.getStatus() != ClaimStatus.OPEN) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a " + claim.getStatus() + " claim cannot be part-settled; only an OPEN one can");
        }
        requireSettleFourEyes(claim, by);
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        requireProofs(sheetId, person, claim, dueNow(sheetId, person, claim));
        Claim part = split(sheetId, id, amount, by);
        return changeStatus(sheetId, part.getId(), ClaimStatus.SETTLED, by, null, true);
    }

    /**
     * Raise a claim's proofs count by one. Refused (409) for a SETTLED or VOID claim and a claim dated
     * in a closed period.
     */
    @Transactional
    public Claim addProof(String sheetId, Long id, String kind, String by) {
        Claim claim = claims.findWithLockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        if (claim.getStatus() == ClaimStatus.SETTLED || claim.getStatus() == ClaimStatus.VOID
                || claim.getStatus() == ClaimStatus.DELETED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a " + claim.getStatus() + " claim takes no more proofs");
        }
        periods.requireOpenOn(sheetId, claim.getPeriodDate());
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        claim.addProof(kind);
        Claim saved = claims.saveAndFlush(claim);
        if (kind == null) {
            auditClaim("CLAIM_PROOF_ADDED", sheetId, by, person, claim, claim.getNumber(), "proofs", claim.getProofs());
        } else {
            auditClaim("CLAIM_PROOF_ADDED", sheetId, by, person, claim, claim.getNumber(), "proofs", claim.getProofs(),
                    "kind", kind);
        }
        return saved;
    }

    /**
     * Remind an OPEN or PENDING claim: writes REMIND and marks the claim reminded on the sheet's today.
     * Refused (409) for a claim in any other status and for one already reminded today. With an escalation
     * gap set, a claim whose previous reminder was at least that many days before today is escalated
     * (ESCALATE, after the REMIND line), once per claim ever.
     */
    @Transactional
    public Claim remind(String sheetId, Long id, String by) {
        Claim claim = claims.findWithLockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        if (!claim.getStatus().isOpen()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a " + claim.getStatus() + " claim cannot be reminded; only an OPEN or PENDING one can");
        }
        LocalDate today = sheets.today(sheetId);
        if (today.equals(claim.getRemindedOn())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the claim was already reminded today");
        }
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        LocalDate previous = claim.getRemindedOn();
        Integer gap = sheets.settings(sheetId).escalateAfter();
        boolean escalate = gap != null && previous != null && !claim.isEscalated()
                && !previous.plusDays(gap).isAfter(today);
        claim.setRemindedOn(today);
        if (escalate) {
            claim.setEscalated(true);
        }
        Claim saved = claims.saveAndFlush(claim);
        auditClaim("REMIND", sheetId, by, person, claim, claim.getNumber());
        if (escalate) {
            auditClaim("ESCALATE", sheetId, by, person, claim, claim.getNumber());
        }
        return saved;
    }

    /**
     * A steward waives an OPEN or PENDING claim's late charge: it bears none from then on, whatever its
     * overdue state (CLAIM_WAIVED). Refused (409) for a user who is not a steward, a claim in any other
     * status and a claim already waived.
     */
    @Transactional
    public Claim waive(String sheetId, Long id, String by) {
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Claim claim = claims.findWithLockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        if (roles.roleOf(sheetId, by) != Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "only a steward waives a claim's late charge");
        }
        if (!claim.getStatus().isOpen()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a " + claim.getStatus() + " claim cannot be waived; only an OPEN or PENDING one can");
        }
        if (claim.isWaived()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the claim's late charge is already waived");
        }
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        claim.setWaived(true);
        Claim saved = claims.saveAndFlush(claim);
        auditClaim("CLAIM_WAIVED", sheetId, by, person, claim, claim.getNumber());
        rollup.report(sheetId, by, before);
        return saved;
    }

    /**
     * Hold an OPEN or PENDING claim, or release it when held (CLAIM_HELD / CLAIM_RELEASED): a held
     * claim, unless bound by a statement, is left out of the live totals as a held person's claims are.
     * Refused (409) for a claim in any other status.
     */
    @Transactional
    public Claim toggleHold(String sheetId, Long id, String by) {
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Claim claim = claims.findWithLockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        if (!claim.getStatus().isOpen()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a " + claim.getStatus() + " claim cannot be held or released; only an OPEN or PENDING one can");
        }
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        claim.setHeld(!claim.isHeld());
        Claim saved = claims.saveAndFlush(claim);
        auditClaim(saved.isHeld() ? "CLAIM_HELD" : "CLAIM_RELEASED", sheetId, by, person, claim, claim.getNumber());
        rollup.report(sheetId, by, before);
        return saved;
    }

    /**
     * A claim whose due is above the proof threshold in force on its date (its person's grade's own when
     * set, else the sheet's) cannot be settled or approved
     * while it has no proofs, nor while the sheet's proof kinds are set and it lacks a proof of one of
     * them (409); a due of n/a and no threshold need none.
     */
    private void requireProofs(String sheetId, Person person, Claim claim, BigDecimal due) {
        BigDecimal threshold = sheets.proofThreshold(sheetId, person.gradeOn(claim.getDate()), claim.getDate());
        if (threshold != null && due != null && due.compareTo(threshold) > 0) {
            if (claim.getProofs() == 0) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "a claim with a due above the proof threshold needs a proof first");
            }
            for (String kind : sheets.proofKinds(sheetId)) {
                if (claim.getProofsOfKind(kind) == 0) {
                    throw new ResponseStatusException(HttpStatus.CONFLICT,
                            "a claim with a due above the proof threshold needs a " + kind + " proof first");
                }
            }
        }
    }

    /**
     * A claim whose due is above the note threshold in force on its date cannot be opened while its
     * note is empty (409); a due of n/a and no threshold need none.
     */
    private void requireNote(String sheetId, Claim claim, BigDecimal due) {
        BigDecimal threshold = sheets.noteThreshold(sheetId, claim.getDate());
        if (threshold != null && due != null && due.compareTo(threshold) > 0
                && (claim.getNote() == null || claim.getNote().isBlank())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a claim with a due above the note threshold needs a note first");
        }
    }

    /**
     * Defer an OPEN claim until a date after the sheet's today: until the sheet's today reaches it the
     * claim counts in no total, is not overdue, cannot be settled and is left unbound by a statement.
     * Refused (409) for a claim that is not OPEN, a date not after today, and a claim dated in a closed
     * period.
     */
    @Transactional
    public Claim defer(String sheetId, Long id, LocalDate until, String by) {
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Claim claim = claims.findWithLockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        if (claim.getStatus() != ClaimStatus.OPEN) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a " + claim.getStatus() + " claim cannot be deferred; only an OPEN one can");
        }
        LocalDate today = sheets.today(sheetId);
        if (until == null || !until.isAfter(today)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a claim is deferred to a date after today");
        }
        periods.requireOpenOn(sheetId, claim.getPeriodDate());
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        claim.setDeferredUntil(until);
        Claim saved = claims.saveAndFlush(claim);
        auditClaim("CLAIM_DEFERRED", sheetId, by, person, claim, claim.getNumber(), "until", until);
        rollup.report(sheetId, by, before);
        return saved;
    }

    /**
     * A steward re-dates an OPEN or PENDING claim. The due-by stays as it was fixed and a figure bound by
     * a statement stays bound; so the claim stays in the period of its due-by and keeps its number.
     * Refused (409) for a user who is not a steward, a claim that is not OPEN or PENDING, a claim whose
     * due-by is in a closed period, and a new date after the person retired.
     */
    @Transactional
    public Claim redate(String sheetId, Long id, LocalDate date, String by) {
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Claim claim = claims.findWithLockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        if (roles.roleOf(sheetId, by) != Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "only a steward re-dates a claim");
        }
        if (!claim.getStatus().isOpen()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a " + claim.getStatus() + " claim cannot be re-dated; only an OPEN or PENDING one can");
        }
        LocalDate old = claim.getDate();
        // the claim's period is that of its due-by, which a re-date leaves as it is (so it keeps its number)
        periods.requireOpenOn(sheetId, claim.getPeriodDate());
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        requireNotAfterRetirement(person, date);
        claim.setDate(date);
        Claim saved = claims.saveAndFlush(claim);
        auditClaim("CLAIM_REDATED", sheetId, by, person, claim, claim.getNumber(), "old", old, "new", date);
        rollup.report(sheetId, by, before);
        return saved;
    }

    /**
     * A steward sets a DRAFT, OPEN or PENDING claim's due-by directly. A due-by set so stays as set (a
     * holiday added later does not move it); overdue, the late charge, grace and the claim's period
     * follow it. Refused (409) for a user who is not a steward, a claim of any other status, and a claim
     * whose due-by now or new due-by is in a closed period.
     */
    @Transactional
    public Claim setDueBy(String sheetId, Long id, LocalDate dueBy, String by) {
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Claim claim = claims.findWithLockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        if (roles.roleOf(sheetId, by) != Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "only a steward sets a claim's due-by");
        }
        if (claim.getStatus() != ClaimStatus.DRAFT && !claim.getStatus().isOpen()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a " + claim.getStatus()
                    + " claim's due-by cannot be set; only a DRAFT, OPEN or PENDING one's can");
        }
        LocalDate old = rollup.late(sheetId).dueBy(claim);
        periods.requireOpenOn(sheetId, claim.getPeriodDate());
        periods.requireOpenOn(sheetId, dueBy);
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        claim.setDueBy(dueBy);
        claim.setDueBySet(true);
        Claim saved = claims.saveAndFlush(claim);
        auditClaim("CLAIM_DUE_BY_SET", sheetId, by, person, claim, claim.getNumber(), "old", old, "new", dueBy);
        rollup.report(sheetId, by, before);
        return saved;
    }

    /** The sheet's today as the store holds it now (none for a sheet not yet stored). */
    @Transactional(readOnly = true)
    public LocalDate todayOf(String sheetId) {
        return rollup.late(sheetId).today();
    }

    /**
     * A steward approves a PENDING claim: it becomes SETTLED, its due fixed as it is at this moment
     * (its bound figure, else live, with its late charge frozen in). Refused (409) for a claim that is not PENDING, for a
     * user who is not a steward, and for the user who opened the claim.
     */
    @Transactional
    public Claim approve(String sheetId, Long id, String by) {
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Claim claim = pending(sheetId, id, by);
        if (by.equals(claim.getOpenedBy())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the user who opened a claim cannot approve it");
        }
        if (by.equals(claim.getEditedBy())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the user who last edited a claim cannot approve it");
        }
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        BigDecimal due = dueNow(sheetId, person, claim);
        requireProofs(sheetId, person, claim, due);
        claim.setStatus(ClaimStatus.SETTLED);
        claim.setSettledDue(due);
        // an approved claim takes the next number of its sequence then (one numbered already keeps it)
        if (claim.getNumber() == null) {
            claim.setNumber(nextNumber(sheetId, claim.getPeriodDate()));
        }
        Claim saved = claims.saveAndFlush(claim);
        logStatus(sheetId, person, saved, by);
        auditClaim("CLAIM_APPROVED", sheetId, by, person, claim, claim.getNumber(), "due", shown(due));
        watches.notifyWatchers(sheetId, by, person, claim.getNumber());
        rollup.report(sheetId, by, before);
        return saved;
    }

    /**
     * Number a bulk settle batch: the sheet's next batch number, kept on each claim the bulk settle
     * settled (or made PENDING), then one BATCH_SETTLED line with the batch's number, its claim count
     * and the frozen figures of those SETTLED added up. Nothing for an empty batch.
     */
    @Transactional
    public void markSettleBatch(String sheetId, List<Claim> settled, String by) {
        if (settled.isEmpty()) {
            return;
        }
        long batch = sheets.nextSettleBatch(sheetId);
        BigDecimal total = BigDecimal.ZERO.setScale(2);
        for (Claim done : settled) {
            Claim c = claims.findWithLockByIdAndSheetId(done.getId(), sheetId).orElse(null);
            if (c == null) {
                continue;
            }
            c.setSettleBatch(batch);
            claims.saveAndFlush(c);
            if (c.getStatus() == ClaimStatus.SETTLED && c.getSettledDue() != null) {
                total = total.add(c.getSettledDue());
            }
        }
        audit.change("BATCH_SETTLED", sheetId, by, "batch", batch, "count", settled.size(), "total",
                total.setScale(2, RoundingMode.HALF_UP).toPlainString());
    }

    /**
     * A steward rejects a PENDING claim with a reason: it goes back to OPEN, bound again by its
     * person's last statement if that statement included it. Refused (409) for a claim that is not
     * PENDING or a user who is not a steward; refused (400) for a blank reason.
     */
    @Transactional
    public Claim reject(String sheetId, Long id, String reason, String by) {
        if (reason == null || reason.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a reason is required to reject a claim");
        }
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Claim claim = pending(sheetId, id, by);
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        claim.setStatus(ClaimStatus.OPEN);
        Claim saved = claims.saveAndFlush(claim);
        logStatus(sheetId, person, saved, by);
        auditClaim("CLAIM_REJECTED", sheetId, by, person, claim, claim.getNumber(), "reason", reason);
        rollup.report(sheetId, by, before);
        return saved;
    }

    /**
     * A steward re-settles a SETTLED claim: its figure is frozen again at what it would be today as an
     * OPEN claim bound by no statement (today's rates, grades, floor and late charge). Refused (409) for
     * a user who is not a steward, a claim that is not SETTLED, and a claim dated in a closed period.
     */
    @Transactional
    public Claim resettle(String sheetId, Long id, String by) {
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Claim claim = claims.findWithLockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        if (roles.roleOf(sheetId, by) != Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "only a steward re-settles a claim");
        }
        if (claim.getStatus() != ClaimStatus.SETTLED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a " + claim.getStatus() + " claim cannot be re-settled");
        }
        periods.requireOpenOn(sheetId, claim.getPeriodDate());
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        BigDecimal old = claim.getSettledDue();
        BigDecimal due = rollup.dueAsOpenUnbound(sheetId, person, claim);
        claim.setSettledDue(due);
        Claim saved = claims.saveAndFlush(claim);
        logStatus(sheetId, person, saved, by);
        auditClaim("CLAIM_RESETTLED", sheetId, by, person, claim, claim.getNumber(),
                "old", shownDue(old), "new", shownDue(due));
        watches.notifyWatchers(sheetId, by, person, claim.getNumber());
        rollup.report(sheetId, by, before);
        return saved;
    }

    /**
     * A SETTLED claim may be voided only by a steward, and only while the sheet's today is at most 7 days
     * after the date its status log shows it was (last) settled; anything else is refused (409).
     */
    private void requireVoidableSettled(String sheetId, Claim claim, String by) {
        if (roles.roleOf(sheetId, by) != Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "only a steward voids a settled claim");
        }
        LocalDate settledOn = null;
        for (ClaimLogEntry e : log.findBySheetIdAndClaimIdOrderByIdAsc(sheetId, claim.getId())) {
            if (e.getStatus() == ClaimStatus.SETTLED) {
                settledOn = e.getOn();
            }
        }
        LocalDate today = sheets.today(sheetId);
        if (settledOn == null || today.isAfter(settledOn.plusDays(7))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a settled claim can be voided only within 7 days of its settlement");
        }
    }

    private static String shownDue(BigDecimal due) {
        return due == null ? "n/a" : due.setScale(2).toPlainString();
    }

    /** A PENDING claim a steward or the person's approver may decide on (409 when it is not PENDING or the user is neither). */
    private Claim pending(String sheetId, Long id, String by) {
        Claim claim = claims.findWithLockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        periods.requireOpenOn(sheetId, claim.getPeriodDate());
        if (claim.getStatus() != ClaimStatus.PENDING) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a " + claim.getStatus() + " claim is not pending approval");
        }
        if (roles.roleOf(sheetId, by) != Role.STEWARD && !people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .map(p -> p.isApprover(by)).orElse(false)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "only a steward or the person's approver approves or rejects a claim");
        }
        return claim;
    }

    private static String shown(BigDecimal due) {
        return due == null ? "n/a" : due.toPlainString();
    }

    /**
     * The due a claim has now: the figure its statement bound, else the one at the rate in force on
     * its date, with its late charge on top, at least the floor on its date; none (n/a) when there is no figure.
     */
    private BigDecimal dueNow(String sheetId, Person person, Claim claim) {
        if (claim.isBound()) {
            // the due its statement bound, late charge and floor included
            return claim.getStatedDue();
        }
        RoundingMode rounding = rollup.late(sheetId).rounding(rollup.roundOn(sheetId, claim));
        BigDecimal base = rates.dueOn(sheetId, person.gradeOn(claim.getDate()), claim.getAmount(), claim.getDate(),
                        claim.getAddedSeq(), rounding);
        // the floor on the figure, then the late charge on the floored figure (a correction has neither)
        return rollup.late(sheetId).due(claim, person.gradeOn(claim.getDate()), base);
    }

    /**
     * Whether a user settles a claim outright: a clerk only when its due is at or below the clerk limit
     * in force on the claim's date — the person's grade's own (their grade then) when one is set, else the sheet's; a due of n/a is within any limit, no limit allows any due, and a steward settles anything.
     */
    private boolean withinClerkLimit(String sheetId, String by, Person person, Claim claim, BigDecimal due) {
        BigDecimal limit = sheets.clerkLimitOn(sheetId, person.gradeOn(claim.getDate()), claim.getDate());
        if (limit == null || due == null || due.compareTo(limit) <= 0) {
            return true;
        }
        return roles.roleOf(sheetId, by) == Role.STEWARD;
    }

    /**
     * A negative amount (a correction) must name, by number, a SETTLED claim of the same person; a
     * claim that is not a correction names none. Anything else is refused (409).
     */
    private void requireCorrects(String sheetId, Long personId, BigDecimal amount, String corrects, Long self) {
        if (amount.signum() >= 0) {
            if (corrects != null) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "only a negative amount corrects a claim");
            }
            return;
        }
        if (corrects == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "a negative amount must name the settled claim it corrects");
        }
        Claim target = claims.findBySheetIdAndPersonIdAndNumber(sheetId, personId, corrects)
                .filter(c -> c.getStatus() == ClaimStatus.SETTLED).orElse(null);
        if (target == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "claim " + corrects + " is not a settled claim of this person");
        }
        // a correction may not exceed what remains of its target: the target's amount less the
        // corrections already made against it (VOID and DELETED ones left out)
        BigDecimal remaining = target.getAmount();
        for (Claim c : claims.findBySheetIdAndPersonIdOrderByIdDesc(sheetId, personId)) {
            if (corrects.equals(c.getCorrects()) && !c.getId().equals(self)
                    && c.getStatus() != ClaimStatus.VOID && c.getStatus() != ClaimStatus.DELETED) {
                remaining = remaining.add(c.getAmount());
            }
        }
        if (amount.negate().compareTo(remaining) > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the correction exceeds what remains of claim "
                    + corrects + ", " + remaining.max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP).toPlainString());
        }
    }

    /**
     * The number a claim takes when it is settled or approved: the next sheet-wide one within the fiscal year of the claim's
     * period date ({@code FY<year>-<n>}, the year the fiscal year starts in, counting from 1 in each
     * fiscal year, shared across the sheet's tree), or, while period numbering is in force
     * (its from-date set and the sheet's today on or after it), the next in the claim's period
     * ({@code <period name>-<n>}), or for a claim in no period the next of its own sequence ({@code X-<n>}).
     */
    public String nextNumber(String sheetId, LocalDate periodDate) {
        if (!sheets.periodNumberingInForce(sheetId)) {
            int fiscalYear = sheets.settings(sheetId).fiscalYearOf(periodDate);
            return "FY" + fiscalYear + "-" + sheets.nextFiscalClaimNumber(sheetId, fiscalYear);
        }
        return periods.periodOn(sheetId, periodDate)
                .map(p -> p.getName() + "-" + sheets.nextSequenceNumber(sheetId, "period:" + p.getId()))
                .orElseGet(() -> "X-" + sheets.nextSequenceNumber(sheetId, "none"));
    }

    /**
     * A claim dated after its person's retirement date, or after the from-date and before the to-date
     * of one of their past retirements, is refused (409).
     */
    private static void requireNotAfterRetirement(Person person, LocalDate on) {
        if ((person.getRetiredFrom() != null && on.isAfter(person.getRetiredFrom()))
                || person.inPastRetirement(on)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "the claim is dated after " + person.getName() + " retired");
        }
    }

    /**
     * Record a change to a claim; a claim with a number carries number= after its date, and any
     * further fields ({@code extra}: key, value, ...) follow at the end of the line.
     */
    private void auditClaim(String event, String sheetId, String by, Person person, Claim claim, String number,
            Object... extra) {
        List<Object> fields = new ArrayList<>(List.of("person", person.getName(),
                "amount", claim.getAmount().setScale(2, RoundingMode.UNNECESSARY).toPlainString(),
                "date", claim.getDate()));
        if (number != null) {
            fields.add("number");
            fields.add(number);
        }
        fields.addAll(Arrays.asList(extra));
        audit.change(event, sheetId, by, fields.toArray());
    }
}
