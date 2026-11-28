package net.officefloor.hq.app.claim;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.history.AsOfRunner;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.role.ViewerGoesThrough;
import org.springframework.http.HttpStatus;
import net.officefloor.hq.app.rollup.RollupService;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/sheets/{sheet}")
@Validated
public class ClaimController {

    /**
     * One share of a claim: the holder (by id and name), their percent (two decimals), and the grade the
     * holder had on the claim's date (their part is worked out at that grade's rate; none: no grade).
     */
    public record ShareView(Long personId, String name, String pct, String grade) {
    }

    /** The share form: the person to share the claim with and the percent (two decimals, above 0.00). */
    public record ShareForm(@NotNull Long personId,
            @NotNull @Pattern(regexp = "\\s*\\d+(\\.\\d{1,2})?\\s*") String share,
            @NotBlank @Size(max = 100) String by) {
        BigDecimal shareValue() {
            return new BigDecimal(share.trim()).setScale(2);
        }
    }

    /** One status a claim took, on the sheet's today then. */
    public record StatusChange(ClaimStatus status, LocalDate on) {
    }

    /** A claim as the screen shows it: the amount always with two decimals. */
    public record ClaimView(Long id, Long personId, String amount, LocalDate date, String note,
            ClaimStatus status, String number, String settledDue, String openedBy, boolean stated,
            String statedDue, String corrects, LocalDate roundOn, LocalDate dueBy, List<String> log, boolean deferred,
            LocalDate deferredUntil, int proofs, List<StatusChange> history, String splitFrom, String lockedBy,
            boolean lateEntry, LocalDate remindedOn, String ref, String tags, String voidReason, List<String> comments,
            Long settleBatch, List<String> lines, Long addedSeq, boolean waived, int proofsReceipt, int proofsPhoto, boolean held,
            List<ShareView> shares, String ownerGrade, boolean ownerRetired, String reviewAssigned) {

        /**
         * The view with the claim's shares (in the order added), and — for working out each holder's
         * part — the grade its own person had on its date and whether that person's retirement date is reached.
         */
        public ClaimView withShares(List<ShareView> shares, String ownerGrade, boolean ownerRetired) {
            return new ClaimView(id, personId, amount, date, note, status, number, settledDue, openedBy, stated,
                    statedDue, corrects, roundOn, dueBy, log, deferred, deferredUntil, proofs, history, splitFrom,
                    lockedBy, lateEntry, remindedOn, ref, tags, voidReason, comments, settleBatch, lines, addedSeq,
                    waived, proofsReceipt, proofsPhoto, held, shares, ownerGrade, ownerRetired, reviewAssigned);
        }

        /** The view, with the claim's status log (oldest first), deferral as of the sheet's {@code today}. */
        public static ClaimView of(Claim c, List<ClaimLogEntry> log, List<ClaimComment> comments, LocalDate today) {
            return of(c, c.getDate(), log, comments, List.of(), today);
        }

        /** As above, with the claim's lines (in the order added). */
        public static ClaimView of(Claim c, List<ClaimLogEntry> log, List<ClaimComment> comments,
                List<ClaimLine> lines, LocalDate today) {
            return of(c, c.getDate(), log, comments, lines, today);
        }

        /**
         * The view, with the date its live figures round by (a correction's: its corrected claim's) and
         * the claim's status log (oldest first).
         */
        public static ClaimView of(Claim c, LocalDate roundOn, List<ClaimLogEntry> log, List<ClaimComment> comments,
                List<ClaimLine> lines, LocalDate today) {
            // a voided claim keeps showing the deferral it had while its date is still ahead (it counts
            // in no total either way)
            boolean deferred = c.isDeferredOn(today) || (c.getStatus() == ClaimStatus.VOID
                    && c.getDeferredUntil() != null && today != null && today.isBefore(c.getDeferredUntil()));
            return new ClaimView(c.getId(), c.getPersonId(),
                    c.getAmount().setScale(2, RoundingMode.UNNECESSARY).toPlainString(), c.getDate(), c.getNote(),
                    c.getStatus(), c.getNumber(),
                    c.getSettledDue() == null ? null : c.getSettledDue().setScale(2).toPlainString(),
                    c.getOpenedBy(), c.isStated(),
                    c.getStatedDue() == null ? null : c.getStatedDue().setScale(2).toPlainString(),
                    c.getCorrects(), roundOn, c.getDueBy(), log.stream().map(ClaimLogEntry::line).toList(), deferred,
                    c.getDeferredUntil(), c.getProofs(),
                    log.stream().map(e -> new StatusChange(e.getStatus(), e.getOn())).toList(), c.getSplitFrom(),
                    c.getLockedBy(), c.isLateEntry(), c.getRemindedOn(), c.getRef(), c.getTags(), c.getVoidReason(),
                    comments.stream().map(ClaimComment::line).toList(), c.getSettleBatch(),
                    lines.stream().map(ClaimLine::line).toList(), c.getAddedSeq(), c.isWaived(),
                    c.getProofReceipts(), c.getProofPhotos(), c.isHeld(), List.of(), null, false, c.getReviewAssigned());
        }
    }

    /**
     * The claim form: an amount (up to two decimals; a negative one is a correction), a date
     * (yyyy-mm-dd; blank takes the sheet's today), a note (may be empty), an external reference (blank: none) and, for a correction, the
     * number of the settled claim it corrects (blank: none).
     */
    public record ClaimForm(
            @NotNull @Pattern(regexp = "\\s*-?\\d+(\\.\\d{1,2})?\\s*") String amount,
            @Size(max = 20) String date,
            @Size(max = 1000) String note,
            @Size(max = 120) String corrects,
            @Size(max = 120) String ref,
            @Size(max = 1000) String tags,
            @NotBlank @Size(max = 100) String by) {

        BigDecimal amountValue() {
            return new BigDecimal(amount.trim()).setScale(2, RoundingMode.UNNECESSARY);
        }

        LocalDate dateValue() {
            if (date == null || date.isBlank()) {
                return null;
            }
            try {
                return LocalDate.parse(date.trim());
            } catch (DateTimeParseException e) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "date must be yyyy-mm-dd");
            }
        }

        String correctsValue() {
            return corrects == null || corrects.isBlank() ? null : corrects.trim();
        }

        /** The external reference, surrounding spaces removed; blank is none. */
        String refValue() {
            return ref == null || ref.isBlank() ? null : ref.trim();
        }

        /** The tags: each trimmed and lower-cased, blanks and repeats dropped, sorted, comma separated; none: null. */
        String tagsValue() {
            if (tags == null) {
                return null;
            }
            List<String> each = java.util.Arrays.stream(tags.split(",")).map(t -> t.trim().toLowerCase(java.util.Locale.ROOT))
                    .filter(t -> !t.isEmpty()).distinct().sorted().toList();
            if (each.stream().anyMatch(t -> t.length() > 200)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a tag is at most 200 characters");
            }
            return each.isEmpty() ? null : String.join(",", each);
        }

        String noteValue() {
            return note == null ? "" : note.trim();
        }
    }

    /** Who is changing a claim's status. */
    public record ByForm(@NotBlank @Size(max = 100) String by) {
    }

    /** Who is assigning a REVIEW claim's review, and the user it is assigned to (a blank user is refused). */
    public record AssignReviewForm(@Size(max = 100) String user, @NotBlank @Size(max = 100) String by) {
    }

    /** Who is voiding a claim, and the reason chosen from the sheet's list (blank: none). */
    public record VoidForm(@Size(max = 200) String reason, @NotBlank @Size(max = 100) String by) {
    }

    /** Who is rejecting a PENDING claim, and why (a reason is required). */
    public record RejectForm(@NotBlank @Size(max = 500) String reason, @NotBlank @Size(max = 100) String by) {
    }

    /** Who is moving a claim, and the person (by id) it moves to. */
    public record ReassignForm(@NotNull Long personId, @NotBlank @Size(max = 100) String by) {
    }

    /** Who is deferring an OPEN claim, and the date (yyyy-mm-dd, after the sheet's today) it is deferred until. */
    public record DeferForm(@Size(max = 20) String until, @NotBlank @Size(max = 100) String by) {

        LocalDate untilValue() {
            if (until == null || until.isBlank()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a date to defer until is required");
            }
            try {
                return LocalDate.parse(until.trim());
            } catch (DateTimeParseException e) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "date must be yyyy-mm-dd");
            }
        }
    }

    /** Who is re-dating an OPEN or PENDING claim, and its new date (yyyy-mm-dd). */
    public record RedateForm(@Size(max = 20) String date, @NotBlank @Size(max = 100) String by) {

        LocalDate dateValue() {
            if (date == null || date.isBlank()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a new date is required");
            }
            try {
                return LocalDate.parse(date.trim());
            } catch (DateTimeParseException e) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "date must be yyyy-mm-dd");
            }
        }
    }

    /** Who is splitting an OPEN claim, and the amount (up to two decimals) split off it. */
    public record SplitForm(@NotNull @Pattern(regexp = "\\s*\\d+(\\.\\d{1,2})?\\s*") String amount,
            @NotBlank @Size(max = 100) String by) {

        BigDecimal amountValue() {
            return new BigDecimal(amount.trim()).setScale(2, RoundingMode.UNNECESSARY);
        }
    }

    /** The claims selected for a bulk action, and who takes it. */
    public record BulkForm(@NotNull @Size(max = 10000) List<@NotNull Long> ids, @NotBlank @Size(max = 100) String by) {
    }

    /** What a bulk open did: how many it opened and how many it refused. */
    public record BulkOpenResult(int opened, int refused) {
    }

    /** What a bulk settle did: how many it settled (or made PENDING) and how many it refused. */
    public record BulkSettleResult(int settled, int refused) {
    }

    /** The claims selected to move together, the person they move to, and who moves them. */
    public record BulkReassignForm(@NotNull @Size(max = 10000) List<@NotNull Long> ids, @NotNull Long personId,
            @NotBlank @Size(max = 100) String by) {
    }

    /** What a bulk reassign did: how many it moved and how many it refused. */
    public record BulkReassignResult(int reassigned, int refused) {
    }

    /** The claims selected to re-date together, their new date (yyyy-mm-dd), and who re-dates them. */
    public record BulkRedateForm(@NotNull @Size(max = 10000) List<@NotNull Long> ids, @Size(max = 20) String date,
            @NotBlank @Size(max = 100) String by) {

        LocalDate dateValue() {
            return new RedateForm(date, by).dateValue();
        }
    }

    /** What a bulk re-date did: how many it re-dated and how many it refused. */
    public record BulkRedateResult(int redated, int refused) {
    }

    /** The claims selected to void together, the reason chosen from the sheet's list (blank: none), and who voids them. */
    public record BulkVoidForm(@NotNull @Size(max = 10000) List<@NotNull Long> ids, @Size(max = 200) String reason,
            @NotBlank @Size(max = 100) String by) {
    }

    /** What a bulk void did: how many it voided and how many it refused. */
    public record BulkVoidResult(int voided, int refused) {
    }

    private final ClaimService service;
    private final ClaimBulkService bulk;
    private final AsOfRunner asOf;

    private final ClaimShareService shares;
    private final PersonRepository people;

    public ClaimController(ClaimService service, ClaimBulkService bulk, AsOfRunner asOf, ClaimShareService shares,
            PersonRepository people) {
        this.shares = shares;
        this.people = people;
        this.asOf = asOf;
        this.service = service;
        this.bulk = bulk;
    }

    /** Open the selected claims together, in list order; each that cannot be opened is refused. */
    @ViewerGoesThrough
    @PostMapping("/claims/bulk-open")
    public BulkOpenResult bulkOpen(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @Valid @RequestBody BulkForm body) {
        ClaimBulkService.Result r = bulk.open(sheet.trim(), body.ids(), body.by().trim());
        return new BulkOpenResult(r.done(), r.refused());
    }

    /** Settle the selected claims together, in list order; each that cannot be settled is refused. */
    @ViewerGoesThrough
    @PostMapping("/claims/bulk-settle")
    public BulkSettleResult bulkSettle(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @Valid @RequestBody BulkForm body) {
        ClaimBulkService.Result r = bulk.settle(sheet.trim(), body.ids(), body.by().trim());
        return new BulkSettleResult(r.done(), r.refused());
    }

    /** Move the selected claims to another person together, in list order; each that cannot move is refused. */
    @ViewerGoesThrough
    @PostMapping("/claims/bulk-reassign")
    public BulkReassignResult bulkReassign(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @Valid @RequestBody BulkReassignForm body) {
        ClaimBulkService.Result r = bulk.reassign(sheet.trim(), body.ids(), body.personId(), body.by().trim());
        return new BulkReassignResult(r.done(), r.refused());
    }

    /** Re-date the selected claims together, in list order; each that cannot be re-dated is refused. */
    @ViewerGoesThrough
    @PostMapping("/claims/bulk-redate")
    public BulkRedateResult bulkRedate(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @Valid @RequestBody BulkRedateForm body) {
        ClaimBulkService.Result r = bulk.redate(sheet.trim(), body.ids(), body.dateValue(), body.by().trim());
        return new BulkRedateResult(r.done(), r.refused());
    }

    /** Void the selected claims together, in list order; each that cannot be voided is refused. */
    @ViewerGoesThrough
    @PostMapping("/claims/bulk-void")
    public BulkVoidResult bulkVoid(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @Valid @RequestBody BulkVoidForm body) {
        ClaimBulkService.Result r = bulk.voidAll(sheet.trim(), body.ids(), body.reason(), body.by().trim());
        return new BulkVoidResult(r.done(), r.refused());
    }

    /** Every claim on the sheet, newest first. */
    @GetMapping("/claims")
    public List<ClaimView> list(@PathVariable @NotBlank @Size(max = 100) String sheet) {
        List<Claim> all = service.list(sheet.trim());
        Map<Long, List<ClaimLogEntry>> logs = service.logs(sheet.trim());
        Map<Long, List<ClaimComment>> comments = service.comments(sheet.trim());
        Map<Long, List<ClaimLine>> lines = service.lines(sheet.trim());
        LocalDate today = service.todayOf(sheet.trim());
        Map<Long, List<ClaimShare>> shared = shares.shares(sheet.trim());
        Map<Long, Person> byId = new HashMap<>();
        if (!shared.isEmpty()) {
            people.findBySheetIdOrderByPositionAscIdAsc(sheet.trim()).forEach(p -> byId.put(p.getId(), p));
        }
        return all.stream()
                .map(c -> withShares(ClaimView.of(c, RollupService.roundOn(c, all), logs.getOrDefault(c.getId(), List.of()),
                        comments.getOrDefault(c.getId(), List.of()), lines.getOrDefault(c.getId(), List.of()), today),
                        c, shared.getOrDefault(c.getId(), List.of()), byId, today))
                .toList();
    }

    /** A claim's view with its shares, the holders named as the sheet's people are now. */
    private static ClaimView withShares(ClaimView view, Claim c, List<ClaimShare> held, Map<Long, Person> byId,
            LocalDate today) {
        if (held.isEmpty()) {
            return view;
        }
        Person owner = byId.get(c.getPersonId());
        List<ShareView> shown = held.stream().map(s -> new ShareView(s.getPersonId(),
                byId.containsKey(s.getPersonId()) ? byId.get(s.getPersonId()).getName() : "",
                s.getPct().setScale(2).toPlainString(),
                byId.containsKey(s.getPersonId()) ? byId.get(s.getPersonId()).gradeOn(c.getDate()) : null)).toList();
        return view.withShares(shown, owner == null ? null : owner.gradeOn(c.getDate()),
                owner != null && owner.retiredOn(today));
    }

    /** Share a claim with another person on the sheet at a percent. */
    @PostMapping("/claims/{id}/share")
    public ClaimView share(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long id,
            @Valid @RequestBody ShareForm body) {
        return view(sheet, shares.share(sheet.trim(), id, body.personId(), body.shareValue(), body.by().trim()));
    }

    /** Every tag ever used on the sheet, sorted. */
    @GetMapping("/tags")
    public List<String> tags(@PathVariable @NotBlank @Size(max = 100) String sheet) {
        return service.tags(sheet.trim());
    }

    /** The view of a claim just changed, with its status log. */
    private ClaimView view(String sheet, Claim c) {
        LocalDate today = service.todayOf(sheet.trim());
        List<ClaimShare> held = shares.shares(sheet.trim(), c.getId());
        Map<Long, Person> byId = new HashMap<>();
        if (!held.isEmpty()) {
            people.findBySheetIdOrderByPositionAscIdAsc(sheet.trim()).forEach(p -> byId.put(p.getId(), p));
        }
        return withShares(ClaimView.of(c, service.log(sheet.trim(), c.getId()), service.comments(sheet.trim(), c.getId()),
                service.lines(sheet.trim(), c.getId()), today), c, held, byId, today);
    }

    @PostMapping("/people/{personId}/claims")
    public ClaimView add(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long personId,
            @Valid @RequestBody ClaimForm body) {
        LocalDate date = body.dateValue();
        return view(sheet, service.add(sheet.trim(), personId, body.amountValue(), date, body.noteValue(),
                body.correctsValue(), body.refValue(), body.tagsValue(), body.by().trim()));
    }

    /** Edit a DRAFT claim; any other claim is refused (409). */
    @PutMapping("/claims/{id}")
    public ClaimView edit(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long id,
            @Valid @RequestBody ClaimForm body) {
        LocalDate date = body.dateValue();
        return view(sheet, service.edit(sheet.trim(), id, body.amountValue(), date, body.noteValue(),
                body.correctsValue(), body.refValue(), body.tagsValue(), body.by().trim()));
    }

    /**
     * Open a claim's editor: locks the claim for other users until it is saved or cancelled (or the
     * sheet's today changes). Refused (409) for a claim that cannot be edited (not a DRAFT, or dated in
     * a closed period) and for one whose editor another user holds open.
     */
    @PostMapping("/claims/{id}/lock")
    public ClaimView lock(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long id,
            @Valid @RequestBody ByForm body) {
        return view(sheet, service.lock(sheet.trim(), id, body.by().trim()));
    }

    /** Cancel a claim's editor: releases the lock this user holds on it (if any). */
    @PostMapping("/claims/{id}/unlock")
    public ClaimView unlock(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long id,
            @Valid @RequestBody ByForm body) {
        return view(sheet, service.unlock(sheet.trim(), id, body.by().trim()));
    }

    /** Open a DRAFT claim. */
    @PostMapping("/claims/{id}/open")
    public ClaimView open(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long id,
            @Valid @RequestBody ByForm body) {
        return view(sheet, service.changeStatus(sheet.trim(), id, ClaimStatus.OPEN, body.by().trim()));
    }

    /** Review a REVIEW claim (a steward): it becomes OPEN, with no number until it is settled. */
    @PostMapping("/claims/{id}/review")
    public ClaimView review(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long id,
            @Valid @RequestBody ByForm body) {
        return view(sheet, service.review(sheet.trim(), id, body.by().trim()));
    }

    /** Assign a REVIEW claim's review to a user (a steward). */
    @PostMapping("/claims/{id}/assign-review")
    public ClaimView assignReview(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long id,
            @Valid @RequestBody AssignReviewForm body) {
        return view(sheet, service.assignReview(sheet.trim(), id, body.user(), body.by().trim()));
    }

    /** Delete a DRAFT claim: it becomes DELETED. */
    @PostMapping("/claims/{id}/delete")
    public ClaimView delete(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long id,
            @Valid @RequestBody ByForm body) {
        return view(sheet, service.delete(sheet.trim(), id, body.by().trim()));
    }

    /** Restore a DELETED claim to DRAFT, on the sheet-today it was deleted. */
    @PostMapping("/claims/{id}/restore")
    public ClaimView restore(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long id,
            @Valid @RequestBody ByForm body) {
        return view(sheet, service.restore(sheet.trim(), id, body.by().trim()));
    }

    /** Who is settling a claim, and the date it is settled as of (blank: now). */
    public record SettleForm(@NotBlank @Size(max = 100) String by, @Size(max = 20) String on) {

        LocalDate onValue() {
            if (on == null || on.isBlank()) {
                return null;
            }
            try {
                return LocalDate.parse(on.trim());
            } catch (DateTimeParseException e) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "the date must be yyyy-mm-dd");
            }
        }
    }

    /**
     * Settle an OPEN claim (a clerk above the clerk limit makes it PENDING). As of a date on or before
     * the sheet's today, the frozen figure is the claim's due as it stood at the end of that date, as
     * the as-of view works it out; a date after today, or a claim not on the sheet then, is refused (409).
     */
    @PostMapping("/claims/{id}/settle")
    public ClaimView settle(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long id,
            @Valid @RequestBody SettleForm body) {
        String sheetId = sheet.trim();
        LocalDate on = body.onValue();
        if (on == null) {
            return view(sheet, service.changeStatus(sheetId, id, ClaimStatus.SETTLED, body.by().trim()));
        }
        LocalDate today = service.todayOf(sheetId);
        if (today == null || on.isAfter(today)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the date is after the sheet's today");
        }
        ClaimService.DueThen then = asOf.run(sheetId, on, () -> service.dueThen(sheetId, id))
                .orElse(new ClaimService.DueThen(false, null));
        if (!then.existed()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the claim was not on the sheet then");
        }
        return view(sheet, service.settleAsOf(sheetId, id, body.by().trim(), on, then.due()));
    }

    /** A proof's kind (receipt or photo; blank: none chosen, a receipt) and who adds it. */
    public record ProofForm(@Size(max = 30) @Pattern(regexp = "\\s*(receipt|photo)?\\s*") String kind,
            @NotBlank @Size(max = 100) String by) {

        /** The kind chosen; none when blank. */
        String kindValue() {
            return kind == null || kind.isBlank() ? null : kind.trim();
        }
    }

    /** Raise a claim's proofs count by one (not a SETTLED or VOID claim, nor one dated in a closed period). */
    @PostMapping("/claims/{id}/proof")
    public ClaimView addProof(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long id,
            @Valid @RequestBody ProofForm body) {
        return view(sheet, service.addProof(sheet.trim(), id, body.kindValue(), body.by().trim()));
    }

    /** A comment on a claim: its text (blank is refused) and who writes it. */
    public record CommentForm(@Size(max = 1000) String text, @NotBlank @Size(max = 100) String by) {
    }

    /** Comment a claim: kept with who wrote it and the sheet's today. A blank comment is refused. */
    @PostMapping("/claims/{id}/comments")
    public ClaimView comment(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long id,
            @Valid @RequestBody CommentForm body) {
        return view(sheet, service.comment(sheet.trim(), id, body.text(), body.by().trim()));
    }

    /**
     * A line of a claim: a label (blank is refused), a quantity (a whole number, at least 1) and a unit
     * amount (up to two decimals), and who adds it.
     */
    public record LineForm(@Size(max = 200) String label,
            @NotNull @Pattern(regexp = "\\s*\\d{1,9}\\s*") String qty,
            @NotNull @Pattern(regexp = "\\s*\\d{1,15}(\\.\\d{1,2})?\\s*") String unit,
            @NotBlank @Size(max = 100) String by) {

        int qtyValue() {
            return Integer.parseInt(qty.trim());
        }

        BigDecimal unitValue() {
            return new BigDecimal(unit.trim()).setScale(2, RoundingMode.UNNECESSARY);
        }
    }

    /** Add a line to a DRAFT claim: its amount becomes its lines' total. */
    @PostMapping("/claims/{id}/lines")
    public ClaimView addLine(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long id,
            @Valid @RequestBody LineForm body) {
        return view(sheet, service.addLine(sheet.trim(), id, body.label(), body.qtyValue(), body.unitValue(),
                body.by().trim()));
    }

    /** Remind an OPEN or PENDING claim, once per sheet-today. */
    @PostMapping("/claims/{id}/remind")
    public ClaimView remind(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long id,
            @Valid @RequestBody ByForm body) {
        return view(sheet, service.remind(sheet.trim(), id, body.by().trim()));
    }

    /** Waive an OPEN or PENDING claim's late charge (a steward), once. */
    @PostMapping("/claims/{id}/waive")
    public ClaimView waive(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long id,
            @Valid @RequestBody ByForm body) {
        return view(sheet, service.waive(sheet.trim(), id, body.by().trim()));
    }

    /** Hold or release an OPEN or PENDING claim (a toggle). */
    @PostMapping("/claims/{id}/hold")
    public ClaimView hold(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long id,
            @Valid @RequestBody ByForm body) {
        return view(sheet, service.toggleHold(sheet.trim(), id, body.by().trim()));
    }

    /** Defer an OPEN claim until a date after the sheet's today. */
    @PostMapping("/claims/{id}/defer")
    public ClaimView defer(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long id,
            @Valid @RequestBody DeferForm body) {
        return view(sheet, service.defer(sheet.trim(), id, body.untilValue(), body.by().trim()));
    }

    /** Re-date an OPEN or PENDING claim (a steward). */
    @PostMapping("/claims/{id}/redate")
    public ClaimView redate(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long id,
            @Valid @RequestBody RedateForm body) {
        return view(sheet, service.redate(sheet.trim(), id, body.dateValue(), body.by().trim()));
    }

    /** Set a DRAFT, OPEN or PENDING claim's due-by directly (a steward). */
    @PostMapping("/claims/{id}/due-by")
    public ClaimView setDueBy(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long id,
            @Valid @RequestBody RedateForm body) {
        return view(sheet, service.setDueBy(sheet.trim(), id, body.dateValue(), body.by().trim()));
    }

    /** Split an amount off an OPEN claim into a new OPEN claim: the new claim. */
    @PostMapping("/claims/{id}/split")
    public ClaimView split(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long id,
            @Valid @RequestBody SplitForm body) {
        return view(sheet, service.split(sheet.trim(), id, body.amountValue(), body.by().trim()));
    }

    /** Part-settle an OPEN claim: split the amount off it and settle the new claim at once: the new claim. */
    @PostMapping("/claims/{id}/settle-part")
    public ClaimView settlePart(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long id,
            @Valid @RequestBody SplitForm body) {
        return view(sheet, service.settlePart(sheet.trim(), id, body.amountValue(), body.by().trim()));
    }

    /** Approve a PENDING claim (a steward other than who opened it): it becomes SETTLED. */
    @PostMapping("/claims/{id}/approve")
    public ClaimView approve(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long id,
            @Valid @RequestBody ByForm body) {
        return view(sheet, service.approve(sheet.trim(), id, body.by().trim()));
    }

    /** Re-settle a SETTLED claim (a steward): its figure frozen again at today's live figure. */
    @PostMapping("/claims/{id}/resettle")
    public ClaimView resettle(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long id,
            @Valid @RequestBody ByForm body) {
        return view(sheet, service.resettle(sheet.trim(), id, body.by().trim()));
    }

    /** Reject a PENDING claim with a reason (a steward): it goes back to OPEN. */
    @PostMapping("/claims/{id}/reject")
    public ClaimView reject(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long id,
            @Valid @RequestBody RejectForm body) {
        return view(sheet, service.reject(sheet.trim(), id, body.reason().trim(), body.by().trim()));
    }

    /** Move a DRAFT, OPEN or PENDING claim to another person (a steward). */
    @PostMapping("/claims/{id}/reassign")
    public ClaimView reassign(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long id,
            @Valid @RequestBody ReassignForm body) {
        return view(sheet, service.reassign(sheet.trim(), id, body.personId(), body.by().trim()));
    }

    /** Void a DRAFT, OPEN or PENDING claim. */
    @PostMapping("/claims/{id}/void")
    public ClaimView voidClaim(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long id,
            @Valid @RequestBody VoidForm body) {
        return view(sheet, service.changeStatus(sheet.trim(), id, ClaimStatus.VOID, body.by().trim(), body.reason()));
    }
}
