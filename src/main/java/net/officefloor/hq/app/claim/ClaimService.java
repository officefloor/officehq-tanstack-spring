package net.officefloor.hq.app.claim;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.holiday.HolidayService;
import net.officefloor.hq.app.period.Period;
import net.officefloor.hq.app.period.PeriodService;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.person.PersonService;
import net.officefloor.hq.app.rate.Rate;
import net.officefloor.hq.app.rate.RateChain;
import net.officefloor.hq.app.settings.Role;
import net.officefloor.hq.app.settings.SettingsService;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetService;
import net.officefloor.hq.app.voidreason.VoidReasonService;
import net.officefloor.hq.app.watch.WatchService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/** The claims people make on each sheet. */
@Service
public class ClaimService {

    private final ClaimRepository claims;
    private final HolidayService holidays;
    private final PersonRepository people;
    private final RateChain rates;
    private final SheetService sheets;
    private final Audit audit;
    private final RollupService rollup;
    private final PeriodService periods;
    private final PersonService personService;
    private final SettingsService settings;
    private final TransactionTemplate transactions;
    private final ClaimLogRepository log;
    private final WatchService watches;
    private final RetiredNumberRepository retiredNumbers;
    private final VoidReasonService voidReasons;
    private final ClaimCommentRepository comments;
    private final ClaimLineRepository lines;
    private final ClaimShareRepository shares;

    public ClaimService(ClaimRepository claims, PersonRepository people, RateChain rates, SheetService sheets,
            Audit audit, RollupService rollup, PeriodService periods, PersonService personService,
            SettingsService settings, TransactionTemplate transactions, ClaimLogRepository log,
            WatchService watches, RetiredNumberRepository retiredNumbers, HolidayService holidays,
            VoidReasonService voidReasons, ClaimCommentRepository comments, ClaimLineRepository lines,
            ClaimShareRepository shares) {
        this.shares = shares;
        this.lines = lines;
        this.comments = comments;
        this.voidReasons = voidReasons;
        this.holidays = holidays;
        this.retiredNumbers = retiredNumbers;
        this.watches = watches;
        this.log = log;
        this.transactions = transactions;
        this.settings = settings;
        this.personService = personService;
        this.periods = periods;
        this.rollup = rollup;
        this.claims = claims;
        this.people = people;
        this.rates = rates;
        this.sheets = sheets;
        this.audit = audit;
    }

    /** The sheet's claims, newest first. */
    @Transactional
    public List<Claim> list(String sheetId, String user) {
        sheets.load(sheetId, user);
        return claims.listBySheetId(sheetId);
    }

    /**
     * Add a claim for a person; a missing date takes the sheet's entry date, else its today. Its due-by is fixed here, from
     * the terms in force on the day it is created (the sheet's today); only a holiday added on or before it re-fixes it, with the same terms.
     */
    @Transactional
    public Claim add(String sheetId, String user, long personId, BigDecimal amount, LocalDate date, String note,
            String corrects, String ref, String tags) {
        // a missing date takes the sheet's entry date while one is set, else the sheet's today
        LocalDate today = sheets.entryDate(sheetId, user);
        Person person = people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        LocalDate on = date == null ? today : date;
        requireNotRetired(person, on);
        // The due-by is fixed now: the claim's date plus the terms in force today (the sheet's today) - the
        // person's own, else those of the grade they have today, else the sheet's. The claim belongs to the period its due-by falls in.
        int terms = dueTerms(sheetId, user, person, on);
        LocalDate dueBy = holidays.businessDaysAfter(sheetId, on, terms);
        periods.requireOpen(sheetId, dueBy);
        requireValidCorrection(sheetId, personId, amount, corrects, null);
        requireFreeRef(sheetId, ref, null);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Claim claim = new Claim(sheetId, personId, amount, on, dueBy, terms, note, corrects);
        claim.reference(ref);
        claim.tag(tags);
        claim.listAt(claims.nextListOrder());
        boolean late = periods.softClosedOn(sheetId, dueBy);
        if (late) {
            claim.markLateEntry();
        }
        Claim added = claims.saveAndFlush(claim);
        logStatus(sheetId, user, person, added);
        List<String> extra = new ArrayList<>();
        if (added.getRef() != null) {
            extra.add("ref=" + added.getRef());
        }
        if (added.getTags() != null) {
            extra.add("tags=" + added.getTags());
        }
        record("CLAIM_ADDED", user, person, added, added.getNumber(), extra.toArray(String[]::new));
        if (late) {
            record("LATE_ENTRY", user, person, added, added.getNumber());
        }
        rollup.audit(sheetId, user, before);
        return added;
    }

    /**
     * Quick-add: a DRAFT claim of this amount, dated the sheet's today with an empty note, for the
     * person going by this name (or alias); a name not on the sheet first adds that person with the sheet's default grade. One
     * change: a refused claim rolls back the person added for it, and writes nothing.
     */
    @Transactional
    public Claim quickAdd(String sheetId, String user, String name, BigDecimal amount) {
        String grade = sheets.load(sheetId, user).getQuickAddGrade();
        Person person = people.findOneGoingBy(sheetId, Person.keyOf(name))
                .orElseGet(() -> personService.add(sheetId, user, name, grade, null, null));
        return add(sheetId, user, person.getId(), amount, null, "", null, null, null);
    }

    /** A claim as it stood before a paste, for matching the paste's lines against. */
    private record PastedMatch(Long id, Long personId, ClaimStatus status, LocalDate date, String note,
            BigDecimal amount) {
    }

    /** The claim form's amount: up to two decimals, negative only for a correction. */
    private static final java.util.regex.Pattern PASTE_AMOUNT = java.util.regex.Pattern.compile("-?\\d{1,13}(\\.\\d{1,2})?");

    /**
     * Paste claims: each non-blank line is name,amount,date,note (the date blank for the sheet's
     * today, the note optional and may hold commas) for the person on the sheet going by that name.
     * In order, each line's claim is added and then opened by this user exactly as the open button
     * would. A line whose date and note match one of the person's claims as they stood before the
     * paste (never a void or deleted one) updates the newest such DRAFT to its amount instead of adding
     * one, and opens it; a line whose matches hold no DRAFT is refused. One change: if any line or open
     * is refused (422/404/409/403) nothing is added and nothing is written. Returns how many lines went through.
     */
    @Transactional
    public int paste(String sheetId, String user, String text) {
        sheets.load(sheetId, user);
        List<String> lines = text == null ? List.of()
                : text.lines().filter(l -> !l.isBlank()).toList();
        if (lines.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, "Paste at least one line");
        }
        // the claims as they stood before the paste, newest first: two lines of one paste never match each other
        List<PastedMatch> before = claims.listBySheetId(sheetId).stream()
                .map(c -> new PastedMatch(c.getId(), c.getPersonId(), c.getStatus(), c.getDate(),
                        c.getNote() == null ? "" : c.getNote().trim(), c.getAmount()))
                .toList();
        int n = 0;
        for (String line : lines) {
            n++;
            String[] parts = line.split(",", 4);
            if (parts.length < 2 || parts[0].isBlank()) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT,
                        "Line " + n + " needs name,amount,date,note");
            }
            String amountText = parts[1].trim();
            if (!PASTE_AMOUNT.matcher(amountText).matches()) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT,
                        "Line " + n + ": the amount must have at most two decimals");
            }
            LocalDate date = null;
            if (parts.length > 2 && !parts[2].isBlank()) {
                try {
                    date = LocalDate.parse(parts[2].trim());
                } catch (java.time.format.DateTimeParseException e) {
                    throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT,
                            "Line " + n + ": the date must be yyyy-MM-dd");
                }
            }
            String note = parts.length > 3 ? parts[3].trim() : "";
            // the note may end with " #<reference>": that part is the claim's reference
            String ref = null;
            int hash = note.lastIndexOf(" #");
            if (hash >= 0) {
                ref = note.substring(hash + 2);
                note = note.substring(0, hash).trim();
            }
            if (note.length() > 1000) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, "Line " + n + ": the note is too long");
            }
            final int lineNo = n;
            Person person = people.findOneGoingBy(sheetId, Person.keyOf(parts[0]))
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT,
                            "Line " + lineNo + ": no one on the sheet goes by " + parts[0].trim()));
            BigDecimal amount = new BigDecimal(amountText).setScale(2);
            LocalDate on = date == null ? sheets.entryDate(sheetId, user) : date;
            final String lineNote = note;
            // matched against the person's claims as they stood before the paste (never a void or deleted one)
            List<PastedMatch> matches = before.stream()
                    .filter(c -> c.personId().equals(person.getId()))
                    .filter(c -> c.status() != ClaimStatus.VOID && c.status() != ClaimStatus.DELETED)
                    .filter(c -> on.equals(c.date()) && lineNote.equals(c.note()))
                    .toList();
            long id;
            if (matches.isEmpty()) {
                id = add(sheetId, user, person.getId(), amount, date, note, null, ref, null).getId();
            } else {
                // the newest matching DRAFT (the list is newest first)
                PastedMatch draft = matches.stream().filter(c -> c.status() == ClaimStatus.DRAFT).findFirst()
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT,
                                "Line " + lineNo + ": it matches a claim of " + person.getName()
                                        + " that is no longer a DRAFT"));
                id = draft.id();
                Claim current = claims.lockByIdAndSheetId(id, sheetId).orElseThrow();
                if (current.getAmount().compareTo(amount) != 0) {
                    updateAmount(sheetId, user, id, amount);
                }
            }
            // opened exactly as the open button would
            moveTo(sheetId, user, id, ClaimStatus.OPEN);
        }
        return n;
    }

    /**
     * Change a DRAFT claim's amount, date and note; a missing date takes the sheet's today. A claim
     * past DRAFT is refused (409): to change an open claim, void it and add a new one.
     */
    @Transactional
    public Claim update(String sheetId, String user, long id, BigDecimal amount, LocalDate date, String note,
            String corrects, String ref, String tags) {
        LocalDate today = sheets.today(sheetId, user);
        Claim claim = claims.lockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
        if (claim.getStatus() != ClaimStatus.DRAFT) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Only a DRAFT claim can be edited; this one is " + claim.getStatus());
        }
        requireNotLockedAgainst(claim, user);
        // an edit leaves the due-by, and so the claim's period, as it is
        periods.requireOpen(sheetId, claim.getDueBy());
        requireNotRetired(people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person")),
                date == null ? today : date);
        requireValidCorrection(sheetId, claim.getPersonId(), amount, corrects, claim.getId());
        requireAmountOfLines(claim, amount);
        requireFreeRef(sheetId, ref, claim.getId());
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        claim.change(amount, date == null ? today : date, note, corrects);
        claim.reference(ref);
        claim.tag(tags);
        claim.lockFor(null);
        claim.editedBy(user);
        Claim edited = claims.saveAndFlush(claim);
        Person person = people.findByIdAndSheetId(edited.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        record("CLAIM_EDITED", user, person, edited, edited.getNumber());
        rollup.audit(sheetId, user, before);
        return edited;
    }

    /**
     * Change only a DRAFT claim's amount, in its row: the claim keeps its stored date, note and
     * correction, and the change follows exactly the rules (and the audit) of {@link #update}.
     */
    @Transactional
    public Claim updateAmount(String sheetId, String user, long id, BigDecimal amount) {
        Claim claim = claims.lockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
        return update(sheetId, user, id, amount, claim.getDate(), claim.getNote(), claim.getCorrects(),
                claim.getRef(), claim.getTags());
    }

    /**
     * Change a claim's amount only if it is still a DRAFT, exactly as {@link #updateAmount} would:
     * true when it was changed; false, writing nothing, for a claim in any other status, one that is
     * gone, or one already of that amount.
     */
    @Transactional
    public boolean updateDraftAmount(String sheetId, String user, long id, BigDecimal amount) {
        Claim claim = claims.lockByIdAndSheetId(id, sheetId).orElse(null);
        if (claim == null || claim.getStatus() != ClaimStatus.DRAFT || claim.getAmount().compareTo(amount) == 0) {
            return false;
        }
        updateAmount(sheetId, user, id, amount);
        return true;
    }

    /**
     * Open a claim's editor: the claim is locked for every other user until the editor is saved or
     * cancelled, or the sheet's today changes. Refused, taking no lock, for a claim that cannot be
     * edited: one past DRAFT or in a closed period (409), or one another user is editing (423). A
     * user edits one claim of a sheet at a time: any other claim they held is released.
     */
    @Transactional
    public Claim lockForEdit(String sheetId, String user, long id) {
        sheets.load(sheetId, user);
        Claim claim = claims.lockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
        if (claim.getStatus() != ClaimStatus.DRAFT) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Only a DRAFT claim can be edited; this one is " + claim.getStatus());
        }
        periods.requireOpen(sheetId, claim.getDueBy());
        requireNotLockedAgainst(claim, user);
        for (Claim held : claims.findBySheetIdAndLockedBy(sheetId, user)) {
            if (!held.getId().equals(claim.getId())) {
                held.lockFor(null);
            }
        }
        claim.lockFor(user);
        return claims.saveAndFlush(claim);
    }

    /** Close a claim's editor (cancel): the lock this user holds on it is released; another's is left. */
    @Transactional
    public void unlock(String sheetId, String user, long id) {
        sheets.load(sheetId, user);
        claims.lockByIdAndSheetId(id, sheetId).filter(c -> user.equals(c.getLockedBy())).ifPresent(c -> {
            c.lockFor(null);
            claims.saveAndFlush(c);
        });
    }

    /** Release every claim lock on the sheet (its today changed). */
    @Transactional
    public void releaseLocks(String sheetId) {
        claims.releaseLocks(sheetId);
    }

    /** Refuse (423) a change to a claim whose editor another user has open. */
    private static void requireNotLockedAgainst(Claim claim, String user) {
        if (claim.isLockedAgainst(user)) {
            throw new ResponseStatusException(HttpStatus.LOCKED,
                    "This claim is being edited by " + claim.getLockedBy());
        }
    }

    /**
     * Move a claim to a new status; a move its current status does not allow is refused (409), and
     * the user who opened or last edited a claim may not settle it (403). A clerk settling a claim whose due is above
     * the sheet's clerk limit makes it PENDING instead, for a steward to approve or reject.
     */
    @Transactional
    public Claim moveTo(String sheetId, String user, long id, ClaimStatus next) {
        return moveTo(sheetId, user, id, next, null);
    }

    /**
     * Move a claim to a new status, as {@link #moveTo(String, String, long, ClaimStatus)}; a void
     * carries a reason from the sheet's list, needed while that list is not empty.
     */
    @Transactional
    public Claim moveTo(String sheetId, String user, long id, ClaimStatus next, String voidReason) {
        return moveTo(sheetId, user, id, next, voidReason, false);
    }

    /**
     * Part-settle an OPEN claim: split the amount off it exactly as {@link #split} does, then settle the
     * new claim at once by the user exactly as {@link #moveTo} does (PENDING when above a clerk's limit).
     * The four-eyes rule and the proof rule are judged on the original claim, not the new one (whose
     * opener is the user). If the split or the settle would be refused, the whole action is refused and
     * nothing changes. The new claim is returned.
     */
    @Transactional
    public Claim partSettle(String sheetId, String user, long id, BigDecimal amount) {
        sheets.load(sheetId, user);
        Claim claim = claims.lockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
        settings.requireAllowed(sheetId, user, "settle", "Your role may not settle a claim");
        if (claim.getStatus() != ClaimStatus.OPEN) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Only an OPEN claim can be part-settled; this one is " + claim.getStatus());
        }
        if (claim.isOpenerOrEditor(user)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "The user who opened or last edited a claim cannot settle it");
        }
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        requireProof(sheetId, user, person, claim, shown(sheetId, user, person, claim, ClaimStatus.OPEN), "settled");
        Claim part = split(sheetId, user, id, amount);
        return moveTo(sheetId, user, part.getId(), ClaimStatus.SETTLED, null, true);
    }

    /**
     * Move a claim, as {@link #moveTo(String, String, long, ClaimStatus, String)}; when {@code judgedOnOriginal}
     * (a part-settle's new claim) the four-eyes and proof rules were already judged on the original claim.
     */
    private Claim moveTo(String sheetId, String user, long id, ClaimStatus next, String voidReason,
            boolean judgedOnOriginal) {
        return moveTo(sheetId, user, id, next, voidReason, judgedOnOriginal, null, null);
    }

    /**
     * Settle a claim as of a date on or before the sheet's today, as {@link #moveTo} settles it, but
     * with {@code due} (its due as it stood at the end of {@code on}, worked out by the caller in the
     * as-of view) as the figure it freezes; CLAIM_SETTLED ends with on=&lt;date&gt;.
     */
    @Transactional
    public Claim settleAsOf(String sheetId, String user, long id, LocalDate on, BigDecimal due) {
        return moveTo(sheetId, user, id, ClaimStatus.SETTLED, null, false, on, due);
    }

    private Claim moveTo(String sheetId, String user, long id, ClaimStatus next, String voidReason,
            boolean judgedOnOriginal, LocalDate asOf, BigDecimal asOfDue) {
        if (next == ClaimStatus.PENDING) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A claim becomes PENDING only by being settled");
        }
        if (next == ClaimStatus.DRAFT || next == ClaimStatus.DELETED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A claim is deleted or restored, not moved");
        }
        if (next == ClaimStatus.REVIEW) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A claim goes to REVIEW only by being opened");
        }
        sheets.load(sheetId, user);
        Claim claim = claims.lockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
        periods.requireOpen(sheetId, claim.getDueBy());
        switch (next) {
            case OPEN -> settings.requireAllowed(sheetId, user, "open", "Your role may not open a claim");
            case SETTLED -> settings.requireAllowed(sheetId, user, "settle", "Your role may not settle a claim");
            case VOID -> settings.requireAllowed(sheetId, user, "void", "Your role may not void a claim");
            default -> {
            }
        }
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        ClaimStatus was = claim.getStatus();
        if (next == ClaimStatus.SETTLED && was == ClaimStatus.OPEN && !judgedOnOriginal
                && claim.isOpenerOrEditor(user)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "The user who opened or last edited a claim cannot settle it");
        }
        // Settling and re-opening are not how a PENDING claim moves: a steward approves or rejects it.
        // A REVIEW claim becomes OPEN only by a steward's review.
        if ((was == ClaimStatus.PENDING && next != ClaimStatus.VOID)
                || (was == ClaimStatus.REVIEW && next != ClaimStatus.VOID) || !was.canBecome(next)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "A " + was + " claim cannot become " + next);
        }
        if (next == ClaimStatus.OPEN) {
            requireUnderCap(sheetId, claim);
            requireUnderMaxOpen(sheetId, user, claim);
        }
        if (next == ClaimStatus.VOID && was == ClaimStatus.SETTLED) {
            requireVoidableSettled(sheetId, user, claim);
        }
        String reason = next == ClaimStatus.VOID ? voidReasons.requireReason(sheetId, voidReason) : null;
        if (next == ClaimStatus.SETTLED && claim.isDeferredOn(sheets.today(sheetId, user))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "The claim is deferred until " + claim.getDeferredUntil() + " and cannot be settled before then");
        }
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        BigDecimal settling = null;
        if (next == ClaimStatus.SETTLED) {
            // Settling freezes the late charge in with the figure under it.
            settling = asOf != null ? asOfDue : shown(sheetId, user, person, claim, was);
            if (!judgedOnOriginal) {
                requireProof(sheetId, user, person, claim, settling, "settled");
            }
            if (!withinLimit(sheetId, user, person, claim, settling)) {
                next = ClaimStatus.PENDING;
            }
        }
        if (next == ClaimStatus.OPEN && person.isFlaggedOn(sheets.today(sheetId, user))
                && settings.roleOf(sheetId, user) != Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    person.getName() + " is flagged: only a steward can open their claim");
        }
        if (next == ClaimStatus.OPEN) {
            requireNote(sheetId, user, claim, shown(sheetId, user, person, claim, was));
            if (needsReview(sheetId, user, person, claim)) {
                next = ClaimStatus.REVIEW;
            }
        }
        claim.moveTo(next);
        if (next == ClaimStatus.OPEN) {
            // numbered only when it is settled
            claim.openedBy(user);
        } else if (next == ClaimStatus.REVIEW) {
            claim.openedBy(user);
            claim.sentToReviewOn(sheets.today(sheetId, user));
        } else if (next == ClaimStatus.PENDING) {
            claim.wentPendingOn(sheets.today(sheetId, user));
        } else if (next == ClaimStatus.SETTLED) {
            claim.fixDue(settling);
            numberAtSettlement(sheetId, user, claim);
        } else if (next == ClaimStatus.VOID) {
            claim.voidedFor(reason);
        }
        Claim moved = claims.saveAndFlush(claim);
        logStatus(sheetId, user, person, moved);
        String event = switch (next) {
            case OPEN -> "CLAIM_OPENED";
            case PENDING -> "CLAIM_PENDING";
            case SETTLED -> "CLAIM_SETTLED";
            case VOID -> "CLAIM_VOIDED";
            case REVIEW -> "CLAIM_REVIEW";
            case DRAFT, DELETED -> throw new IllegalStateException("Deleting and restoring are not moves");
        };
        // A voided claim keeps its number (never given to another); a settled claim's line ends with the due it keeps.
        String number = moved.getNumber();
        if (next == ClaimStatus.SETTLED) {
            if (asOf != null) {
                record(event, user, person, moved, number, "due=" + dueText(moved.getSettledDue()), "on=" + asOf);
            } else {
                record(event, user, person, moved, number, "due=" + dueText(moved.getSettledDue()));
            }
            watches.notifyWatchers(sheetId, user, person, number);
        } else if (was == ClaimStatus.SETTLED) {
            // Voiding a settled claim takes its frozen figure out of every total.
            record(event, user, person, moved, number,
                    withReason(reason, "reversed=" + dueText(moved.getSettledDue())));
        } else {
            record(event, user, person, moved, number, withReason(reason));
        }
        rollup.audit(sheetId, user, before);
        return moved;
    }

    /**
     * Whether a claim being opened goes to REVIEW instead: its due (as it would show once open) is
     * above the review threshold in force on its date. A due of n/a and a date with no threshold do not.
     */
    private boolean needsReview(String sheetId, String user, Person person, Claim claim) {
        BigDecimal threshold = sheets.load(sheetId, user).reviewThresholdOn(claim.getDate());
        if (threshold == null) {
            return false;
        }
        BigDecimal due = shown(sheetId, user, person, claim, ClaimStatus.OPEN);
        return due != null && due.compareTo(threshold) > 0;
    }

    /**
     * A steward reviews a REVIEW claim: it becomes OPEN (CLAIM_REVIEWED, then
     * CLAIM_OPENED); it is numbered only when settled. It keeps the user who opened it. Anyone but a steward is refused
     * (403); a claim not REVIEW, or one in a closed period (409).
     */
    @Transactional
    public Claim review(String sheetId, String user, long id) {
        sheets.load(sheetId, user);
        Claim claim = claims.lockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
        if (settings.roleOf(sheetId, user) != Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only a steward can review a claim");
        }
        if (claim.getStatus() != ClaimStatus.REVIEW) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Only a REVIEW claim can be reviewed; this one is " + claim.getStatus());
        }
        periods.requireOpen(sheetId, claim.getDueBy());
        requireUnderCap(sheetId, claim);
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        claim.moveTo(ClaimStatus.OPEN);
        Claim moved = claims.saveAndFlush(claim);
        logStatus(sheetId, user, person, moved);
        record("CLAIM_REVIEWED", user, person, moved, null);
        record("CLAIM_OPENED", user, person, moved, moved.getNumber());
        rollup.audit(sheetId, user, before);
        return moved;
    }

    /**
     * A steward assigns a REVIEW claim to a user to review (REVIEW_ASSIGNED, ending user=&lt;user&gt;).
     * Anyone but a steward is refused (403); a blank user (400); a claim not REVIEW (409).
     */
    @Transactional
    public Claim assignReview(String sheetId, String user, long id, String assignee) {
        sheets.load(sheetId, user);
        Claim claim = claims.lockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
        if (settings.roleOf(sheetId, user) != Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only a steward can assign a review");
        }
        if (assignee == null || assignee.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Name the user to review the claim");
        }
        if (claim.getStatus() != ClaimStatus.REVIEW) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Only a REVIEW claim can be assigned for review; this one is " + claim.getStatus());
        }
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        claim.assignReviewTo(assignee.trim());
        Claim assigned = claims.saveAndFlush(claim);
        record("REVIEW_ASSIGNED", user, person, assigned, assigned.getNumber(), "user=" + assigned.getReviewAssignee());
        return assigned;
    }

    /**
     * Delete a DRAFT claim: it becomes DELETED and counts nowhere. Refused (409) for any other
     * status, a claim in a closed period, or one another user is editing (423).
     */
    @Transactional
    public Claim delete(String sheetId, String user, long id) {
        sheets.load(sheetId, user);
        Claim claim = claims.lockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
        if (claim.getStatus() != ClaimStatus.DRAFT) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Only a DRAFT claim can be deleted; this one is " + claim.getStatus());
        }
        periods.requireOpen(sheetId, claim.getDueBy());
        requireNotLockedAgainst(claim, user);
        return deleteOrRestore(sheetId, user, claim, ClaimStatus.DELETED, "CLAIM_DELETED");
    }

    /**
     * Restore a DELETED claim to DRAFT, on the same sheet-today it was deleted. Refused (409) for a
     * claim not DELETED, one deleted on an earlier day, or one in a closed period.
     */
    @Transactional
    public Claim restore(String sheetId, String user, long id) {
        LocalDate today = sheets.today(sheetId, user);
        Claim claim = claims.lockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
        if (claim.getStatus() != ClaimStatus.DELETED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Only a DELETED claim can be restored; this one is " + claim.getStatus());
        }
        List<ClaimLogEntry> entries = logOf(claim);
        LocalDate deletedOn = null;
        for (ClaimLogEntry e : entries) {
            if (e.getStatus() == ClaimStatus.DELETED) {
                deletedOn = e.getChangedOn();
            }
        }
        if (deletedOn == null || !deletedOn.equals(today)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "A deleted claim can be restored only on the day it was deleted");
        }
        periods.requireOpen(sheetId, claim.getDueBy());
        return deleteOrRestore(sheetId, user, claim, ClaimStatus.DRAFT, "CLAIM_RESTORED");
    }

    private Claim deleteOrRestore(String sheetId, String user, Claim claim, ClaimStatus next, String event) {
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        claim.moveTo(next);
        claim.lockFor(null);
        Claim moved = claims.saveAndFlush(claim);
        logStatus(sheetId, user, person, moved);
        record(event, user, person, moved, moved.getNumber());
        rollup.audit(sheetId, user, before);
        return moved;
    }

    /** A void's audit fields, ending with reason=&lt;reason&gt; when one was given. */
    private static String[] withReason(String reason, String... fields) {
        List<String> all = new ArrayList<>(List.of(fields));
        if (reason != null) {
            all.add("reason=" + reason);
        }
        return all.toArray(String[]::new);
    }

    /** How many days after its settlement a SETTLED claim may still be voided. */
    static final int SETTLED_VOID_DAYS = 7;

    /**
     * Refuse voiding a SETTLED claim unless the user acts as a steward (403) and the sheet's today is
     * no more than {@value #SETTLED_VOID_DAYS} days after the date its status log shows it settled (409).
     */
    private void requireVoidableSettled(String sheetId, String user, Claim claim) {
        if (settings.roleOf(sheetId, user) != Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only a steward can void a settled claim");
        }
        LocalDate settledOn = logOf(claim).stream()
                .filter(e -> e.getStatus() == ClaimStatus.SETTLED)
                .map(ClaimLogEntry::getChangedOn)
                .findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT,
                        "The claim's settlement is not in its status log"));
        LocalDate today = sheets.today(sheetId, user);
        if (today.isAfter(settledOn.plusDays(SETTLED_VOID_DAYS))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "A settled claim can be voided only within " + SETTLED_VOID_DAYS
                            + " days of its settlement (" + settledOn + ")");
        }
    }

    /**
     * Refuse (422) settling or approving a claim whose due is above the proof threshold in force on
     * the claim's date while it has no proof: its person's grade's (the grade on the claim's date)
     * when one is set then, else the sheet's. While the sheet's proof kinds are set, such a claim also
     * needs at least one proof of each listed kind. A due of n/a and a date with no threshold pass.
     */
    private void requireProof(String sheetId, String user, Person person, Claim claim, BigDecimal due, String verb) {
        BigDecimal threshold = sheets.load(sheetId, user)
                .proofThresholdFor(person.gradeOn(claim.getDate()), claim.getDate());
        if (due == null || threshold == null || due.compareTo(threshold) <= 0) {
            return;
        }
        if (claim.getProofs() == 0) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT,
                    "A claim whose due is above the proof threshold (" + threshold.toPlainString()
                            + ") cannot be " + verb + " without a proof");
        }
        for (String kind : sheets.load(sheetId, user).getProofKinds()) {
            if (claim.proofsOf(kind) == 0) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT,
                        "A claim whose due is above the proof threshold (" + threshold.toPlainString()
                                + ") cannot be " + verb + " without a proof of kind " + kind);
            }
        }
    }

    /**
     * Refuse (422) opening a claim whose due is above the note threshold in force on the claim's date
     * while its note is empty. A due of n/a and a date with no threshold pass.
     */
    private void requireNote(String sheetId, String user, Claim claim, BigDecimal due) {
        BigDecimal threshold = sheets.load(sheetId, user).noteThresholdOn(claim.getDate());
        if (claim.getNote().isBlank() && due != null && threshold != null && due.compareTo(threshold) > 0) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT,
                    "A claim whose due is above the note threshold (" + threshold.toPlainString()
                            + ") cannot be opened with an empty note");
        }
    }

    /**
     * Raise a claim's proofs count by one. Refused (409) for a SETTLED or VOID claim, and for a claim
     * in a closed period (as an edit of it would be). The proof is of a kind, receipt or photo (null or
     * blank: none chosen, a receipt); any other kind is refused (400).
     */
    @Transactional
    public Claim addProof(String sheetId, String user, long id, String kind) {
        String chosen = kind == null || kind.isBlank() ? null : kind.trim();
        if (chosen != null && !chosen.equals(Claim.RECEIPT) && !chosen.equals(Claim.PHOTO)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A proof's kind is receipt or photo");
        }
        sheets.load(sheetId, user);
        Claim claim = claims.lockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
        if (claim.getStatus() == ClaimStatus.SETTLED || claim.getStatus() == ClaimStatus.VOID
                || claim.getStatus() == ClaimStatus.DELETED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "A " + claim.getStatus() + " claim cannot gain a proof");
        }
        periods.requireOpen(sheetId, claim.getDueBy());
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        claim.addProof(chosen == null ? Claim.RECEIPT : chosen);
        Claim proved = claims.saveAndFlush(claim);
        if (chosen == null) {
            record("CLAIM_PROOF_ADDED", user, person, proved, proved.getNumber(), "proofs=" + proved.getProofs());
        } else {
            record("CLAIM_PROOF_ADDED", user, person, proved, proved.getNumber(), "proofs=" + proved.getProofs(),
                    "kind=" + chosen);
        }
        return proved;
    }

    /**
     * Remind an OPEN or PENDING claim: REMIND is written and the claim shows the sheet's today as its
     * reminded date. Refused (409) for a claim in any other status, or one already reminded today.
     * With the sheet's escalation gap set, a claim not yet escalated whose previous reminder was at
     * least that many days before the sheet's today is escalated: ESCALATE is written after REMIND.
     */
    @Transactional
    public Claim remind(String sheetId, String user, long id) {
        Sheet sheet = sheets.load(sheetId, user);
        LocalDate today = sheet.getToday();
        Integer escalateAfter = sheet.getEscalateAfter();
        Claim claim = claims.lockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
        if (claim.getStatus() != ClaimStatus.OPEN && claim.getStatus() != ClaimStatus.PENDING) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Only an OPEN or PENDING claim can be reminded; this one is " + claim.getStatus());
        }
        if (today.equals(claim.getRemindedOn())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This claim was already reminded today");
        }
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        LocalDate previous = claim.getRemindedOn();
        boolean escalate = escalateAfter != null && previous != null && !claim.isEscalated()
                && !previous.plusDays(escalateAfter).isAfter(today);
        claim.remindOn(today);
        if (escalate) {
            claim.escalate();
        }
        Claim reminded = claims.saveAndFlush(claim);
        record("REMIND", user, person, reminded, reminded.getNumber());
        if (escalate) {
            record("ESCALATE", user, person, reminded, reminded.getNumber());
        }
        return reminded;
    }

    /**
     * Defer an OPEN claim until a date after the sheet's today: until the sheet's today reaches it the
     * claim counts in no total, is not overdue, cannot be settled and a statement leaves it unbound. A
     * claim a statement binds when it is deferred keeps all that while bound: the deferral takes effect
     * only once the binding ends (the statement is cancelled, or the next one leaves it unbound).
     * Refused (409) for a claim that is not OPEN, a date not after today, or a claim in a closed period.
     */
    @Transactional
    public Claim defer(String sheetId, String user, long id, LocalDate until) {
        LocalDate today = sheets.today(sheetId, user);
        Claim claim = claims.lockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
        if (claim.getStatus() != ClaimStatus.OPEN) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Only an OPEN claim can be deferred; this one is " + claim.getStatus());
        }
        if (until == null || !until.isAfter(today)) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT,
                    "A claim is deferred to a date after the sheet's today");
        }
        periods.requireOpen(sheetId, claim.getDueBy());
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        claim.deferUntil(until);
        Claim deferred = claims.saveAndFlush(claim);
        record("CLAIM_DEFERRED", user, person, deferred, deferred.getNumber(), "until=" + until);
        rollup.audit(sheetId, user, before);
        return deferred;
    }

    /**
     * Split an amount (more than 0.00, less than the claim's amount) off an OPEN claim: the claim
     * keeps the rest and loses any figure a statement bound it to; a new OPEN claim with the
     * split-off amount, the same date and note, no number (numbered only when settled), opened by the user and with a due-by
     * fixed now from the terms in force on the date, is listed as its person's newest claim and names
     * the original's number (if it has one) as split-from. Refused (403) for a role that may not open a claim; (409)
     * for a claim not OPEN, deferred, or whose due-by is in a closed period (the original claim alone is
     * judged); (422) for an amount out of range. The part is a late entry when its due-by is in a soft-closed period.
     */
    @Transactional
    public Claim split(String sheetId, String user, long id, BigDecimal amount) {
        LocalDate today = sheets.today(sheetId, user);
        Claim claim = claims.lockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
        settings.requireAllowed(sheetId, user, "open", "Your role may not open a claim");
        if (claim.getStatus() != ClaimStatus.OPEN) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Only an OPEN claim can be split; this one is " + claim.getStatus());
        }
        if (claim.isDeferredOn(today)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "The claim is deferred until " + claim.getDeferredUntil() + " and cannot be split");
        }
        periods.requireOpen(sheetId, claim.getDueBy());
        if (amount == null || amount.signum() <= 0 || amount.compareTo(claim.getAmount()) >= 0) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT,
                    "The amount split off must be more than 0.00 and less than the claim's amount");
        }
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        claim.splitOff(amount);
        Claim kept = claims.saveAndFlush(claim);
        LocalDate on = kept.getDate();
        int terms = dueTerms(sheetId, user, person, on);
        LocalDate dueBy = holidays.businessDaysAfter(sheetId, on, terms);
        Claim part = new Claim(sheetId, person.getId(), amount, on, dueBy, terms, kept.getNote(), null);
        part.listAt(claims.nextListOrder());
        part.moveTo(ClaimStatus.OPEN);
        part.openedBy(user);
        part.splitFrom(kept.getNumber());
        part.tag(kept.getTags());
        if (kept.isWaived()) {
            part.waive(); // a part split off a waived claim bears no late charge either
        }
        // the part is a late entry when its own due-by falls in a soft-closed period
        if (periods.softClosedOn(sheetId, dueBy)) {
            part.markLateEntry();
        }
        Claim added = claims.saveAndFlush(part);
        logStatus(sheetId, user, person, added);
        record("CLAIM_SPLIT", user, person, kept, kept.getNumber(), "into=" + (added.getNumber() == null ? "" : added.getNumber()));
        record("CLAIM_OPENED", user, person, added, added.getNumber());
        rollup.audit(sheetId, user, before);
        return added;
    }

    /**
     * A steward approves a PENDING claim: it becomes SETTLED, its due frozen at the figure it shows now.
     * A clerk is refused (403), as is the user who opened or last edited the claim (403); a claim not PENDING (409).
     */
    @Transactional
    public Claim approve(String sheetId, String user, long id) {
        Claim claim = pending(sheetId, user, id, "approve");
        if (claim.isOpenerOrEditor(user)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "The user who opened or last edited a claim cannot approve it");
        }
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        BigDecimal due = shown(sheetId, user, person, claim, ClaimStatus.PENDING);
        requireProof(sheetId, user, person, claim, due, "approved");
        claim.moveTo(ClaimStatus.SETTLED);
        claim.fixDue(due);
        numberAtSettlement(sheetId, user, claim);
        Claim moved = claims.saveAndFlush(claim);
        logStatus(sheetId, user, person, moved);
        record("CLAIM_APPROVED", user, person, moved, moved.getNumber(), "due=" + dueText(moved.getSettledDue()));
        watches.notifyWatchers(sheetId, user, person, moved.getNumber());
        rollup.audit(sheetId, user, before);
        return moved;
    }

    /**
     * A steward re-settles a SETTLED claim: its due is frozen again at the figure it would have today as
     * an open claim bound by no statement (today's rates, grades, floor and late charge). A clerk is
     * refused (403); a claim not SETTLED, or one in a closed period (409).
     */
    @Transactional
    public Claim resettle(String sheetId, String user, long id) {
        sheets.load(sheetId, user);
        Claim claim = claims.lockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
        if (settings.roleOf(sheetId, user) != Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only a steward can re-settle a claim");
        }
        if (claim.getStatus() != ClaimStatus.SETTLED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Only a SETTLED claim can be re-settled; this one is " + claim.getStatus());
        }
        periods.requireOpen(sheetId, claim.getDueBy());
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        BigDecimal old = claim.getSettledDue();
        BigDecimal due = dueNow(sheetId, person, claim);
        if (!claim.isCorrection()) {
            due = sheets.withLateCharge(sheetId, user, sheets.floored(sheetId, due, claim.getDate()),
                    !claim.isWaived(), claim.getDate(), claim.getDueBy(), person.gradeOn(claim.getDate()));
        }
        claim.fixDue(due);
        Claim moved = claims.saveAndFlush(claim);
        logStatus(sheetId, user, person, moved);
        record("CLAIM_RESETTLED", user, person, moved, moved.getNumber(), "old=" + dueText(old),
                "new=" + dueText(moved.getSettledDue()));
        watches.notifyWatchers(sheetId, user, person, moved.getNumber());
        rollup.audit(sheetId, user, before);
        return moved;
    }

    /**
     * A steward rejects a PENDING claim with a reason: it is OPEN again, bound again by its person's
     * latest statement if that statement included it. A clerk is refused (403); a claim not PENDING (409).
     */
    @Transactional
    public Claim reject(String sheetId, String user, long id, String reason) {
        Claim claim = pending(sheetId, user, id, "reject");
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        claim.moveTo(ClaimStatus.OPEN);
        claim.settledInBatch(null); // OPEN again: no longer settled by the batch that sent it PENDING
        Claim moved = claims.saveAndFlush(claim);
        logStatus(sheetId, user, person, moved);
        record("CLAIM_REJECTED", user, person, moved, moved.getNumber(), "reason=" + reason);
        rollup.audit(sheetId, user, before);
        return moved;
    }

    /**
     * A user whose role may reassign (a steward, unless the permission matrix says otherwise) moves a DRAFT, OPEN or PENDING claim to another person on the sheet. It keeps its date
     * and, if it was numbered before numbering moved to settlement, takes the next number in its sequence (an unsettled claim otherwise has none); it loses any figure a statement bound it to, and is listed as the new person's newest claim.
     * A role the permission matrix does not allow is refused (403); a SETTLED or VOID claim, the claim's own person, a claim in a closed
     * period, or a date after the new person's retirement (409).
     */
    @Transactional
    public Claim reassign(String sheetId, String user, long id, long toPersonId) {
        return reassign(sheetId, user, id, toPersonId, false);
    }

    /**
     * Reassign one claim; {@code bulk} is a press of "move selected", where a claim that is already the
     * new person's is moved again (listed as their newest claim) rather than refused.
     */
    private Claim reassign(String sheetId, String user, long id, long toPersonId, boolean bulk) {
        sheets.load(sheetId, user);
        Claim claim = claims.lockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
        settings.requireAllowed(sheetId, user, "reassign", "Your role may not reassign a claim");
        ClaimStatus status = claim.getStatus();
        if (status != ClaimStatus.DRAFT && !status.isOpen()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A " + status + " claim cannot be reassigned");
        }
        Person from = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        Person to = people.findByIdAndSheetId(toPersonId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        if (!bulk && from.getId().equals(to.getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The claim is already " + to.getName() + "'s");
        }
        periods.requireOpen(sheetId, claim.getDueBy());
        requireNotRetired(to, claim.getDate());
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        claim.reassignTo(to.getId(), claims.nextListOrder());
        if (claim.getNumber() != null) {
            // A moved claim takes the next number in its sequence; its old number is never given again.
            if (claim.getNumberSeq() != null) {
                retiredNumbers.save(new RetiredNumber(sheetId, claim.getNumberSeq(), claim.getNumberSeqN()));
            }
            number(sheetId, user, claim);
        }
        Claim moved = claims.saveAndFlush(claim);
        record("CLAIM_REASSIGNED", user, to, moved, moved.getNumber(), "from=" + from.getName(), "to=" + to.getName());
        rollup.audit(sheetId, user, before);
        return moved;
    }

    /** The PENDING claim a steward decides on, locked; refused for a clerk (403) or a claim not PENDING (409). */
    private Claim pending(String sheetId, String user, long id, String verb) {
        sheets.load(sheetId, user);
        Claim claim = claims.lockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
        // the person's approver may approve or reject their claims as a steward may
        boolean approver = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .map(p -> p.isApprover(user)).orElse(false);
        if (!approver && settings.roleOf(sheetId, user) != Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only a steward or the person's approver can " + verb + " a claim");
        }
        if (claim.getStatus() != ClaimStatus.PENDING) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Only a PENDING claim can be " + verb + "d; this one is " + claim.getStatus());
        }
        periods.requireOpen(sheetId, claim.getDueBy());
        return claim;
    }

    /**
     * Add a line to a DRAFT claim: the claim's amount becomes its lines' quantities times their unit
     * amounts added up, and CLAIM_LINE_ADDED is written with that new amount. Adding a line counts as
     * editing the claim. Refused (422) for an empty label, a quantity under 1 or a unit amount that is
     * not a non-negative amount with up to two decimals, or a correction; (409) for a claim not DRAFT or
     * in a closed period; (423) for a claim another user is editing.
     */
    @Transactional
    public Claim addLine(String sheetId, String user, long id, String label, int qty, BigDecimal unit) {
        String trimmed = label == null ? "" : label.trim();
        if (trimmed.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, "A line needs a label");
        }
        if (qty < 1) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, "A line's quantity is at least 1");
        }
        if (unit == null || unit.signum() < 0 || unit.stripTrailingZeros().scale() > 2) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT,
                    "A line's unit amount has up to two decimals");
        }
        sheets.load(sheetId, user);
        Claim claim = claims.lockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
        if (claim.getStatus() != ClaimStatus.DRAFT) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Only a DRAFT claim can gain a line; this one is " + claim.getStatus());
        }
        requireNotLockedAgainst(claim, user);
        periods.requireOpen(sheetId, claim.getDueBy());
        if (claim.isCorrection()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, "A correction cannot have lines");
        }
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        ClaimLine line = lines.saveAndFlush(new ClaimLine(sheetId, claim.getId(), trimmed, qty, unit));
        BigDecimal amount = linesTotal(linesOf(claim));
        claim.change(amount, claim.getDate(), claim.getNote(), claim.getCorrects());
        claim.editedBy(user);
        Claim lined = claims.saveAndFlush(claim);
        record("CLAIM_LINE_ADDED", user, person, lined, lined.getNumber(), "label=" + line.getLabel(),
                "qty=" + line.getQty(), "unit=" + line.getUnit().toPlainString());
        rollup.audit(sheetId, user, before);
        return lined;
    }

    /** The sheet's claim lines, by claim id, each oldest first. */
    @Transactional(readOnly = true)
    public Map<Long, List<ClaimLine>> lines(String sheetId) {
        Map<Long, List<ClaimLine>> byClaim = new HashMap<>();
        for (ClaimLine l : lines.findBySheetIdOrderByIdAsc(sheetId)) {
            byClaim.computeIfAbsent(l.getClaimId(), k -> new ArrayList<>()).add(l);
        }
        return byClaim;
    }

    /** One claim's lines, oldest first. */
    @Transactional(readOnly = true)
    public List<ClaimLine> linesOf(Claim claim) {
        return lines.findBySheetIdAndClaimIdOrderByIdAsc(claim.getSheetId(), claim.getId());
    }

    private static BigDecimal linesTotal(List<ClaimLine> of) {
        return of.stream().map(ClaimLine::total).reduce(BigDecimal.ZERO, BigDecimal::add).setScale(2);
    }

    /** Refuse (422) an edit that types another amount than its lines add up to, on a claim with lines. */
    private void requireAmountOfLines(Claim claim, BigDecimal amount) {
        List<ClaimLine> of = linesOf(claim);
        if (!of.isEmpty() && linesTotal(of).compareTo(amount) != 0) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT,
                    "A claim with lines has the amount of its lines: " + linesTotal(of).toPlainString());
        }
    }

    /**
     * Comment a claim, in any status: the comment keeps the user and the sheet's today, and
     * COMMENT_ADDED is written. Refused (422) for an empty comment.
     */
    @Transactional
    public Claim comment(String sheetId, String user, long id, String text) {
        String trimmed = text == null ? "" : text.trim();
        if (trimmed.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, "A comment cannot be empty");
        }
        LocalDate today = sheets.today(sheetId, user);
        Claim claim = claims.lockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        comments.save(new ClaimComment(sheetId, claim.getId(), trimmed, user, today));
        record("COMMENT_ADDED", user, person, claim, claim.getNumber(), "text=" + trimmed);
        return claim;
    }

    /**
     * Share a claim with another person on the sheet: they hold a share (two decimals, more than 0.00)
     * of its due (CLAIM_SHARED, then how the figures moved). Refused (409) for a SETTLED, VOID or DELETED
     * claim; (422) for the claim's own person, a person already holding a share of it, a share not more
     * than 0.00, or shares that would total more than 100.00.
     */
    @Transactional
    public Claim share(String sheetId, String user, long id, long personId, BigDecimal share) {
        sheets.load(sheetId, user);
        Claim claim = claims.lockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
        if (claim.getStatus() == ClaimStatus.SETTLED || claim.getStatus() == ClaimStatus.VOID
                || claim.getStatus() == ClaimStatus.DELETED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "A " + claim.getStatus() + " claim cannot be shared");
        }
        Person owner = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        Person holder = people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, "No such person on this sheet"));
        if (holder.getId().equals(owner.getId())) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT,
                    "A claim cannot be shared with its own person");
        }
        if (share == null || share.signum() <= 0 || share.stripTrailingZeros().scale() > 2) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, "A share is more than 0.00, with two decimals");
        }
        List<ClaimShare> held = shares.findBySheetIdAndClaimIdOrderByIdAsc(sheetId, claim.getId());
        BigDecimal total = share;
        for (ClaimShare s : held) {
            if (s.getPersonId().equals(holder.getId())) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT,
                        holder.getName() + " already holds a share of this claim");
            }
            total = total.add(s.getShare());
        }
        if (total.compareTo(BigDecimal.valueOf(100)) > 0) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT,
                    "A claim's shares cannot total more than 100.00");
        }
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        ClaimShare added = shares.saveAndFlush(new ClaimShare(sheetId, claim.getId(), holder.getId(), share));
        record("CLAIM_SHARED", user, owner, claim, claim.getNumber(), "with=" + holder.getName(),
                "share=" + added.getShare().toPlainString());
        rollup.audit(sheetId, user, before);
        return claim;
    }

    /** The sheet's claim shares, by claim id, each in the order added. */
    @Transactional(readOnly = true)
    public Map<Long, List<ClaimShare>> shares(String sheetId) {
        Map<Long, List<ClaimShare>> byClaim = new HashMap<>();
        for (ClaimShare s : shares.findBySheetIdOrderByIdAsc(sheetId)) {
            byClaim.computeIfAbsent(s.getClaimId(), k -> new ArrayList<>()).add(s);
        }
        return byClaim;
    }

    /** One claim's shares, in the order added. */
    @Transactional(readOnly = true)
    public List<ClaimShare> sharesOf(Claim claim) {
        return shares.findBySheetIdAndClaimIdOrderByIdAsc(claim.getSheetId(), claim.getId());
    }

    /** The sheet's claim comments, by claim id, each oldest first. */
    @Transactional(readOnly = true)
    public Map<Long, List<ClaimComment>> comments(String sheetId) {
        Map<Long, List<ClaimComment>> byClaim = new HashMap<>();
        for (ClaimComment c : comments.findBySheetIdOrderByIdAsc(sheetId)) {
            byClaim.computeIfAbsent(c.getClaimId(), k -> new ArrayList<>()).add(c);
        }
        return byClaim;
    }

    /** One claim's comments, oldest first. */
    @Transactional(readOnly = true)
    public List<ClaimComment> commentsOf(Claim claim) {
        return comments.findBySheetIdAndClaimIdOrderByIdAsc(claim.getSheetId(), claim.getId());
    }

    /** The sheet's claim status logs, by claim id, each oldest first. */
    @Transactional(readOnly = true)
    public Map<Long, List<ClaimLogEntry>> logs(String sheetId) {
        Map<Long, List<ClaimLogEntry>> byClaim = new HashMap<>();
        for (ClaimLogEntry e : log.findBySheetIdOrderByIdAsc(sheetId)) {
            byClaim.computeIfAbsent(e.getClaimId(), k -> new ArrayList<>()).add(e);
        }
        return byClaim;
    }

    /** One claim's status log, oldest first. */
    @Transactional(readOnly = true)
    public List<ClaimLogEntry> logOf(Claim claim) {
        return log.findBySheetIdAndClaimIdOrderByIdAsc(claim.getSheetId(), claim.getId());
    }

    /** Log the status a claim has just taken: by whom, on the sheet's today, with its due as computed now. */
    private void logStatus(String sheetId, String user, Person person, Claim claim) {
        log.save(new ClaimLogEntry(sheetId, claim.getId(), claim.getStatus(), user, sheets.today(sheetId, user),
                dueText(shown(sheetId, user, person, claim))));
    }

    private static String dueText(BigDecimal due) {
        return due == null ? "n/a" : due.toPlainString();
    }

    /**
     * Number a claim as it is settled (or approved): while the sheet's period numbering is on (a from-date on or before
     * the sheet's today), within the period its due-by falls in (&lt;period&gt;-&lt;n&gt;), or X-&lt;n&gt;
     * when it is in no period; otherwise the next number of the sequence the sheets of its tree share.
     * Taken under the sheet row's lock.
     */
    public void number(String sheetId, String user, Claim claim) {
        Sheet sheet = sheets.load(sheetId, user);
        LocalDate from = sheet.getPeriodNumberingFrom();
        if (from == null || sheet.getToday().isBefore(from)) {
            // Sheet-wide numbering restarts each fiscal year (of the due-by, which places the claim in
            // a period): FY<yyyy>-<n>, the sequence shared by every sheet of the tree.
            int fy = sheet.fiscalYearOf(claim.getDueBy() != null ? claim.getDueBy() : claim.getDate());
            String seq = "FY" + fy;
            java.util.Set<String> tree = sheets.lockTree(sheetId);
            Long held = claims.lastInSequenceAcross(tree, seq);
            Long retired = retiredNumbers.lastInSequenceAcross(tree, seq);
            long n = Math.max(held == null ? 0 : held, retired == null ? 0 : retired) + 1;
            claim.number(seq + "-" + n, seq, n);
            return;
        }
        sheets.lock(sheetId);
        Optional<Period> period = periods.periodOn(sheetId, claim.getDueBy());
        String seq = period.map(p -> "P" + p.getId()).orElse("X");
        String prefix = period.map(Period::getName).orElse("X");
        long n = nextInSequence(sheetId, seq);
        claim.number(prefix + "-" + n, seq, n);
    }

    /** Number a claim as it is settled or approved; one already numbered keeps its number. */
    private void numberAtSettlement(String sheetId, String user, Claim claim) {
        if (claim.getNumber() == null) {
            number(sheetId, user, claim);
        }
    }

    /** The next place in a per-period sequence: after every place a claim holds or has given up. */
    private long nextInSequence(String sheetId, String seq) {
        Long held = claims.lastInSequence(sheetId, seq);
        Long retired = retiredNumbers.lastInSequence(sheetId, seq);
        return Math.max(held == null ? 0 : held, retired == null ? 0 : retired) + 1;
    }

    /**
     * A steward re-dates an OPEN or PENDING claim. Its due-by stays as it was fixed and a figure a
     * statement bound it to stays bound; as its period is the one its due-by falls in, it keeps its
     * period and its number. Refused (403) for anyone but a steward; (409) for a claim not OPEN or
     * PENDING, a claim whose due-by is in a closed period, or a new date after its person's retirement.
     */
    @Transactional
    public Claim redate(String sheetId, String user, long id, LocalDate date) {
        sheets.load(sheetId, user);
        Claim claim = claims.lockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
        if (settings.roleOf(sheetId, user) != Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only a steward can re-date a claim");
        }
        if (!claim.getStatus().isOpen()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Only an OPEN or PENDING claim can be re-dated; this one is " + claim.getStatus());
        }
        periods.requireOpen(sheetId, claim.getDueBy());
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        requireNotRetired(person, date);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        LocalDate old = claim.getDate();
        // the due-by stays, so the claim keeps its period and its number
        claim.redate(date);
        Claim redated = claims.saveAndFlush(claim);
        record("CLAIM_REDATED", user, person, redated, redated.getNumber(), "old=" + old, "new=" + date);
        rollup.audit(sheetId, user, before);
        return redated;
    }

    /**
     * A steward sets a DRAFT, OPEN or PENDING claim's due-by directly (CLAIM_DUE_BY_SET, ending old=&lt;old due-by&gt;
     * new=&lt;new&gt;). It stays as set: a holiday added later does not move it; overdue, the late charge, grace and
     * the claim's period follow it. Refused (403) for anyone but a steward; (409) for a claim in any other status,
     * or when its old or new due-by is inside a closed period.
     */
    @Transactional
    public Claim setDueBy(String sheetId, String user, long id, LocalDate dueBy) {
        sheets.load(sheetId, user);
        Claim claim = claims.lockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
        if (settings.roleOf(sheetId, user) != Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only a steward can set a claim's due-by");
        }
        if (claim.getStatus() != ClaimStatus.DRAFT && !claim.getStatus().isOpen()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Only a DRAFT, OPEN or PENDING claim's due-by can be set; this one is " + claim.getStatus());
        }
        periods.requireOpen(sheetId, claim.getDueBy());
        periods.requireOpen(sheetId, dueBy);
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        LocalDate old = claim.getDueBy();
        claim.setDueBy(dueBy);
        Claim set = claims.saveAndFlush(claim);
        record("CLAIM_DUE_BY_SET", user, person, set, set.getNumber(), "old=" + old, "new=" + dueBy);
        rollup.audit(sheetId, user, before);
        return set;
    }

    /**
     * A steward waives an OPEN or PENDING claim's late charge: it bears none from then on, whatever its
     * overdue state (CLAIM_WAIVED). Refused (403) for anyone but a steward; (409) for a claim not OPEN
     * or PENDING, or one already waived.
     */
    @Transactional
    public Claim waive(String sheetId, String user, long id) {
        sheets.load(sheetId, user);
        Claim claim = claims.lockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
        if (settings.roleOf(sheetId, user) != Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only a steward can waive a claim's late charge");
        }
        if (!claim.getStatus().isOpen()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Only an OPEN or PENDING claim's late charge can be waived; this one is " + claim.getStatus());
        }
        if (claim.isWaived()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This claim's late charge is already waived");
        }
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        claim.waive();
        Claim waived = claims.saveAndFlush(claim);
        record("CLAIM_WAIVED", user, person, waived, waived.getNumber());
        rollup.audit(sheetId, user, before);
        return waived;
    }

    /**
     * Hold an OPEN or PENDING claim, or release it when it is held (CLAIM_HELD / CLAIM_RELEASED). A held
     * open claim counts in no live total, as a held person's claims do, unless a statement binds it.
     * Refused (409) for a claim in any other status.
     */
    @Transactional
    public Claim toggleHold(String sheetId, String user, long id) {
        sheets.load(sheetId, user);
        Claim claim = claims.lockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
        if (!claim.getStatus().isOpen()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Only an OPEN or PENDING claim can be held or released; this one is " + claim.getStatus());
        }
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        boolean hold = !claim.isHeld();
        claim.hold(hold);
        Claim saved = claims.saveAndFlush(claim);
        record(hold ? "CLAIM_HELD" : "CLAIM_RELEASED", user, person, saved, saved.getNumber());
        rollup.audit(sheetId, user, before);
        return saved;
    }

    /**
     * Refuse (409) opening a claim whose due-by falls in a period with a cap when its person already has
     * that many OPEN or PENDING claims in that period.
     */
    private void requireUnderCap(String sheetId, Claim claim) {
        Optional<Period> period = periods.periodOn(sheetId, claim.getDueBy());
        Integer cap = period.map(Period::getCap).orElse(null);
        if (cap == null) {
            return;
        }
        Period p = period.get();
        long open = claims.lockBySheetIdAndPersonId(sheetId, claim.getPersonId()).stream()
                .filter(c -> !c.getId().equals(claim.getId()))
                .filter(c -> c.getStatus() == ClaimStatus.OPEN || c.getStatus() == ClaimStatus.PENDING)
                .filter(c -> c.getDueBy() != null && p.contains(c.getDueBy()))
                .count();
        if (open >= cap) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "The person already has " + cap + " open claims in period " + p.getName() + ", its cap.");
        }
    }

    /**
     * Refuse (409) opening a claim when the sheet has a maximum of open claims and its person already
     * has that many OPEN or PENDING claims.
     */
    private void requireUnderMaxOpen(String sheetId, String user, Claim claim) {
        Integer max = sheets.load(sheetId, user).getMaxOpen();
        if (max == null) {
            return;
        }
        long open = claims.lockBySheetIdAndPersonId(sheetId, claim.getPersonId()).stream()
                .filter(c -> !c.getId().equals(claim.getId()))
                .filter(c -> c.getStatus() == ClaimStatus.OPEN || c.getStatus() == ClaimStatus.PENDING)
                .count();
        if (open >= max) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "The person already has " + max + " open or pending claims, the sheet's maximum.");
        }
    }

    /** How a bulk action went: how many claims it changed and how many it refused. */
    public record BulkResult(int done, int refused) {
    }

    /**
     * Open the selected claims together, in list order (people in their places in the list, newest
     * claim first within a person), numbering each as it opens. Each claim opens in its own change:
     * one that cannot be opened (or is not on the sheet) is refused and left as it is, writing nothing.
     */
    public BulkResult bulkOpen(String sheetId, String user, List<Long> ids) {
        return bulkMove(sheetId, user, ids, ClaimStatus.OPEN);
    }

    /**
     * Settle the selected claims together, all or nothing, in list order, each by exactly the rules of
     * settling one claim (one a clerk settles above the clerk limit goes PENDING and counts as settled).
     * If any selected claim cannot be settled (or is not on the sheet), none is: every one counts as
     * refused and nothing is written. Otherwise they form one batch, and after the claims' own lines a
     * BATCH_SETTLED line gives its number, its count and the frozen figures of those SETTLED added up.
     */
    public BulkResult bulkSettle(String sheetId, String user, List<Long> ids) {
        transactions.executeWithoutResult(t -> sheets.load(sheetId, user));
        Set<Long> selected = new LinkedHashSet<>(ids);
        if (selected.isEmpty()) {
            return new BulkResult(0, 0);
        }
        if (settings.isViewer(sheetId, user) || sheets.isArchived(sheetId)) {
            return new BulkResult(0, selected.size());
        }
        List<Claim> ordered = inListOrder(sheetId, selected);
        if (ordered.size() != selected.size()) {
            // a selected claim not on the sheet is a refusal: none is settled
            return new BulkResult(0, selected.size());
        }
        try {
            transactions.executeWithoutResult(t -> {
                int batch = sheets.nextSettleBatch(sheetId);
                BigDecimal total = BigDecimal.ZERO.setScale(2);
                for (Claim c : ordered) {
                    Claim moved = moveTo(sheetId, user, c.getId(), ClaimStatus.SETTLED);
                    moved.settledInBatch(batch);
                    claims.saveAndFlush(moved);
                    if (moved.getStatus() == ClaimStatus.SETTLED && moved.getSettledDue() != null) {
                        total = total.add(moved.getSettledDue());
                    }
                }
                audit.change("BATCH_SETTLED", sheetId, user, "batch=" + batch, "count=" + ordered.size(),
                        "total=" + total.toPlainString());
            });
        } catch (ResponseStatusException refused) {
            // the whole batch is rolled back: nothing settled, nothing written
            return new BulkResult(0, selected.size());
        }
        return new BulkResult(ordered.size(), 0);
    }

    /**
     * Move the selected claims to another person together, in list order, each in its own change by
     * exactly the rules of reassigning one claim (with its CLAIM_REASSIGNED and rollup lines); one that
     * cannot be moved is refused and left as it is, writing nothing.
     */
    public BulkResult bulkReassign(String sheetId, String user, List<Long> ids, long toPersonId) {
        return bulk(sheetId, user, ids, id -> reassign(sheetId, user, id, toPersonId, true));
    }

    /**
     * Re-date the selected claims together, in list order, each in its own change by exactly the rules
     * of re-dating one claim (with its CLAIM_REDATED and rollup lines); one that cannot be re-dated is
     * refused and left as it is, writing nothing.
     */
    public BulkResult bulkRedate(String sheetId, String user, List<Long> ids, LocalDate date) {
        return bulk(sheetId, user, ids, id -> redate(sheetId, user, id, date));
    }

    /**
     * Void the selected claims together, in list order, each in its own change by exactly the rules of
     * voiding one claim from its row (with its CLAIM_VOIDED and rollup lines), with the reason chosen
     * from the sheet's list; one that cannot be voided is refused and left as it is, writing nothing.
     */
    public BulkResult bulkVoid(String sheetId, String user, List<Long> ids, String reason) {
        return bulk(sheetId, user, ids, id -> moveTo(sheetId, user, id, ClaimStatus.VOID, reason));
    }

    /** Move the selected claims, in list order, each in its own change; a refused one is left as it is. */
    private BulkResult bulkMove(String sheetId, String user, List<Long> ids, ClaimStatus next) {
        return bulk(sheetId, user, ids, id -> moveTo(sheetId, user, id, next));
    }

    /** Take an action on each selected claim, in list order, each in its own change; a refused one is left as it is. */
    private BulkResult bulk(String sheetId, String user, List<Long> ids, java.util.function.LongConsumer action) {
        transactions.executeWithoutResult(t -> sheets.load(sheetId, user));
        Set<Long> selected = new LinkedHashSet<>(ids);
        if (settings.isViewer(sheetId, user) || sheets.isArchived(sheetId)) {
            // a viewer's press, or any on an archived sheet, goes through with nothing done: every selected claim is refused
            return new BulkResult(0, selected.size());
        }
        List<Claim> ordered = inListOrder(sheetId, selected);
        int done = 0;
        for (Claim c : ordered) {
            try {
                transactions.executeWithoutResult(t -> action.accept(c.getId()));
                done++;
            } catch (ResponseStatusException refused) {
                // left as it is
            }
        }
        return new BulkResult(done, selected.size() - done);
    }

    /** The selected claims on the sheet in list order: people in their places in the list, newest claim first within a person. */
    private List<Claim> inListOrder(String sheetId, Set<Long> selected) {
        Map<Long, Integer> personOrder = new HashMap<>();
        List<Person> listed = people.findBySheetIdOrderByListPositionAscIdAsc(sheetId);
        for (int i = 0; i < listed.size(); i++) {
            personOrder.put(listed.get(i).getId(), i);
        }
        // listBySheetId is newest first; the stable sort keeps that order within a person.
        return claims.listBySheetId(sheetId).stream()
                .filter(c -> selected.contains(c.getId()))
                .sorted(Comparator.comparing((Claim c) -> personOrder.getOrDefault(c.getPersonId(), Integer.MAX_VALUE)))
                .toList();
    }

    /**
     * Whether a user may settle a claim of this due outright: a steward settles anything; a due of
     * n/a (null) and no limit are within a clerk's limit. The limit is the one in force on the claim's
     * date: the person's grade's own (the grade on the sheet's today) when one is set, else the sheet's.
     */
    private boolean withinLimit(String sheetId, String user, Person person, Claim claim, BigDecimal due) {
        Sheet sheet = sheets.load(sheetId, user);
        BigDecimal limit = sheet.clerkLimitFor(person.gradeOn(sheet.getToday()), claim.getDate());
        if (due == null || limit == null || due.compareTo(limit) <= 0) {
            return true;
        }
        return settings.roleOf(sheetId, user) == Role.STEWARD;
    }

    /**
     * Refuse (422) a negative amount that does not name, by number, a SETTLED claim of the same
     * person it corrects, and a correction number on an amount that is not negative. A correction may
     * not exceed what remains of its target: the target's amount less the corrections already made
     * against it (VOID and DELETED ones left out, as is {@code self}, the claim being edited).
     */
    private void requireValidCorrection(String sheetId, long personId, BigDecimal amount, String corrects, Long self) {
        if (amount.signum() >= 0) {
            if (corrects != null) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT,
                        "Only a negative amount (a correction) names a claim it corrects");
            }
            return;
        }
        if (corrects == null) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT,
                    "A negative amount is a correction: name the settled claim it corrects");
        }
        List<Claim> mine = claims.lockBySheetIdAndPersonId(sheetId, personId);
        Claim target = mine.stream()
                .filter(c -> corrects.equals(c.getNumber()) && c.getStatus() == ClaimStatus.SETTLED)
                .findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT,
                        "Claim " + corrects + " is not a settled claim of this person"));
        BigDecimal remains = target.getAmount();
        for (Claim c : mine) {
            if (corrects.equals(c.getCorrects()) && !c.getId().equals(self)
                    && c.getStatus() != ClaimStatus.VOID && c.getStatus() != ClaimStatus.DELETED) {
                remains = remains.add(c.getAmount());
            }
        }
        if (amount.negate().compareTo(remains) > 0) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT,
                    "A correction of " + amount.negate() + " exceeds what remains of claim " + corrects + " (" + remains + ")");
        }
    }

    /** Refuse (409) a claim dated after its person's retirement date, or within a past retirement. */
    private static void requireNotRetired(Person person, LocalDate date) {
        if (person.refusesClaimOn(date)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, person.isRetired() && date.isAfter(person.getRetiredFrom())
                    ? person.getName() + " is retired from " + person.getRetiredFrom() + "; a claim cannot be dated after that"
                    : person.getName() + " was retired on " + date + "; a claim cannot be dated within a past retirement");
        }
    }

    /**
     * The due a claim shows: the greater of the floor in force on its date and its {@link #figure}, with
     * the late charge worked out on that floored figure as of the sheet's today on top (an open — OPEN or PENDING — overdue
     * claim's); a settled claim's frozen due; a correction's figure as it is; null for n/a.
     */
    public BigDecimal shown(String sheetId, String user, Person person, Claim claim) {
        return shown(sheetId, user, person, claim, claim.getStatus());
    }

    /** The due a claim shows while in {@code status} (a claim being settled shows what it had while OPEN). */
    private BigDecimal shown(String sheetId, String user, Person person, Claim claim, ClaimStatus status) {
        if (claim.isCorrection()) {
            return figure(sheetId, person, claim); // a correction has no late charge
        }
        BigDecimal figure = figure(sheetId, person, claim, status);
        if (claim.getSettledDue() != null) {
            return figure; // a settled figure stays frozen
        }
        if (claim.isStated() && status.isBound()) {
            return figure; // a statement bound the due as shown then, late charge and floor included
        }
        boolean open = status.isOpen() && !claim.isWaived() && !claim.isDeferredOn(sheets.today(sheetId, user));
        // The floor in force on the claim's date is applied first; the late charge is worked out on the floored figure.
        return sheets.withLateCharge(sheetId, user, sheets.floored(sheetId, figure, claim.getDate()), open,
                claim.getDate(), claim.getDueBy(), person.gradeOn(claim.getDate()));
    }

    /**
     * The figure under a claim's late charge: the due fixed when it was settled, else the due its latest
     * statement bound it to as shown then (late charge included; a PENDING claim too), else its due now; null for n/a.
     */
    public BigDecimal figure(String sheetId, Person person, Claim claim) {
        return figure(sheetId, person, claim, claim.getStatus());
    }

    private BigDecimal figure(String sheetId, Person person, Claim claim, ClaimStatus status) {
        if (claim.getSettledDue() != null) {
            return claim.getSettledDue();
        }
        if (claim.isStated() && status.isBound()) {
            return claim.getStatedDue();
        }
        return dueNow(sheetId, person, claim);
    }

    /**
     * A claim's due now: amount x its person's grade rate in force on the claim's date (of the rates
     * that apply to it: a forward-only rate saved after it was added is left out) / 100, rounded
     * by the sheet's policy date (see {@link #roundDate}) — the rate figure, before any late charge or floor; null with no rate in force then.
     */
    private BigDecimal dueNow(String sheetId, Person person, Claim claim) {
        RoundingMode rounding = sheets.rounding(sheetId, roundDate(sheetId, claim));
        BigDecimal due = Rate.inForceFor(rates.of(sheetId),
                        person.gradeOn(claim.getDate()), claim.getDate(), claim.getAddedSeq())
                .map(r -> claim.getAmount().multiply(r.getPct()).movePointLeft(2).setScale(2, rounding))
                .orElse(null);
        return due;
    }

    /**
     * The date a claim's live figures round by: its own date, or for a correction the date of the
     * claim (same person, by number) it corrects.
     */
    private LocalDate roundDate(String sheetId, Claim claim) {
        if (!claim.isCorrection()) {
            return claim.getDate();
        }
        return claims.findBySheetIdAndPersonIdAndNumber(sheetId, claim.getPersonId(), claim.getCorrects())
                .map(Claim::getDate).orElse(claim.getDate());
    }

    /**
     * Audit a claim change: the person's name, the amount as shown (two decimals) and the date
     * (yyyy-mm-dd), then number=&lt;number&gt; when the claim has one.
     */
    /** Refuse (409) a reference another claim on the sheet already carries, compared without regard to case. */
    private void requireFreeRef(String sheetId, String ref, Long exceptId) {
        String key = Claim.refKeyOf(ref);
        if (key != null && claims.refTaken(sheetId, key, exceptId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "The reference " + Claim.refOf(ref) + " is already used on this sheet");
        }
        if (key != null && key.length() > 200) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, "The reference is too long");
        }
    }

    private void record(String event, String user, Person person, Claim claim, String number, String... more) {
        List<String> fields = new ArrayList<>(List.of("person=" + person.getName(),
                "amount=" + claim.getAmount().toPlainString(), "date=" + claim.getDate()));
        if (number != null) {
            fields.add("number=" + number);
        }
        fields.addAll(List.of(more));
        audit.change(event, claim.getSheetId(), user, fields.toArray(String[]::new));
    }

    /** The terms a claim's due-by is fixed with at creation: the person's own terms in force on the day it is created (the
     *  sheet's today then), else the terms of the grade they had that day in force then, else the sheet's terms then. The due-by is the terms-th
     *  business day after its date over the holidays on the sheet now; adding a holiday re-fixes it
     *  with these same terms (see {@code HolidayService#add}). */
    private int dueTerms(String sheetId, String user, Person person, LocalDate on) {
        // the terms are those in force on the day the claim is created (the sheet's today), not on its date
        Sheet sheet = sheets.load(sheetId, user);
        LocalDate created = sheet.getToday() != null ? sheet.getToday() : on;
        Integer own = person.termsOn(created);
        return own != null ? own : sheet.termsFor(person.gradeOn(created), created);
    }
}
