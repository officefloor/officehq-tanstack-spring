package net.officefloor.hq.app.claim;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.setting.DatedSettings;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/sheets/{sheetId}")
public class ClaimController {

    /**
     * A claim as entered on the form: an amount (a number with up to two decimals; negative for a
     * correction), a date (YYYY-MM-DD; blank takes the sheet's today), a note (may be empty) and the
     * number of the settled claim a correction corrects (blank when not a correction).
     */
    public record ClaimRequest(
            @NotBlank @Size(max = 200) String user,
            @NotNull @Pattern(regexp = "\\s*-?\\d{1,15}(\\.\\d{1,2})?\\s*") String amount,
            @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2})?\\s*") String date,
            @Size(max = 1000) String note,
            @Size(max = 220) @Pattern(regexp = "\\s*(\\S+)?\\s*") String corrects,
            @Size(max = 200) String ref,
            @Size(max = 1000) String tags) {

        /** The corrected claim's number (as it shows: "12", "P1-3" or "X-2"), or null when blank. */
        String correctsValue() {
            return corrects == null || corrects.isBlank() ? null : corrects.trim();
        }

        BigDecimal amountValue() {
            return new BigDecimal(amount.trim()).setScale(2);
        }

        /** The date entered, or null when blank (the sheet's today). */
        LocalDate dateValue() {
            if (date == null || date.isBlank()) {
                return null;
            }
            try {
                return LocalDate.parse(date.trim());
            } catch (DateTimeParseException e) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Not a date: " + date);
            }
        }

        String noteValue() {
            return note == null ? "" : note;
        }
    }

    /** A settle, made by the signed-in user, as of a date (YYYY-MM-DD; blank or absent: the sheet's today). */
    public record SettleRequest(@NotBlank @Size(max = 200) String user, @Size(max = 20) String on) {

        LocalDate onValue() {
            if (on == null || on.isBlank()) {
                return null;
            }
            try {
                return LocalDate.parse(on.trim());
            } catch (DateTimeParseException e) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Not a date: " + on);
            }
        }
    }

    /** A status change, made by the signed-in user. */
    public record StatusRequest(@NotBlank @Size(max = 200) String user) {
    }

    /** A claim, its amount with two decimals, its date as YYYY-MM-DD, its status, its number (null when none)
     *  its due fixed when settled (null when not fixed: the due is live), who opened it (null while a draft),
     *  whether the person's last statement bound it and the figure bound then (null when not bound or n/a),
     *  the number of the settled claim it corrects (null when not a correction), and the date its live
     *  figures round by (its own, or for a correction the date of the claim it corrects), and the order
     *  it was added in across the store (`addedMark`: a forward-only rate applies only to claims marked
     *  above the rate's `forwardAfter`). */
    public record ClaimView(Long id, Long personId, String amount, String date, String note, String status,
            String number, String settledDue, String openedBy, boolean stated, String statedDue, String corrects,
            String roundsBy, String dueBy, List<String> log, String floor, String latePct, boolean deferred,
            String deferredUntil, int proofs, List<LateStep> lateSteps, String splitFrom, String lockedBy,
            boolean lateEntry, String reminded, Integer grace, String ref,
            List<String> tags, String voidReason, List<String> comments, String editedBy, Integer batch,
            List<String> lines, String rounding, Long addedMark, String reviewDay, boolean waived,
            int proofsReceipt, int proofsPhoto, boolean held, List<Share> shares, String reviewAssigned,
            String pendingDay) {

        /** A share of the claim: the holder (another person on the sheet, by id and name) and their percent
         *  (two decimals) of the claim's due. */
        public record Share(Long personId, String name, String share) {
        }

        /** The view with the claim's shares, in the order they were added. */
        public ClaimView withShares(List<Share> of) {
            return new ClaimView(id, personId, amount, date, note, status, number, settledDue, openedBy, stated,
                    statedDue, corrects, roundsBy, dueBy, log, floor, latePct, deferred, deferredUntil, proofs,
                    lateSteps, splitFrom, lockedBy, lateEntry, reminded, grace, ref, tags, voidReason, comments,
                    editedBy, batch, lines, rounding, addedMark, reviewDay, waived, proofsReceipt, proofsPhoto, held,
                    of, reviewAssigned, pendingDay);
        }

        /** The late percent (two decimals) in force from a date (YYYY-MM-DD) on. */
        public record LateStep(String from, String pct) {
        }

        public static ClaimView of(Claim claim) {
            return of(claim, List.of(), List.of(), null, null, null, List.of(), List.of());
        }

        public static ClaimView of(Claim claim, List<Claim> others, List<String> log, DatedSettings dated,
                LocalDate today, Integer grace) {
            return of(claim, others, log, dated, today, grace, List.of(), List.of());
        }

        public static ClaimView of(Claim claim, List<Claim> others, List<String> log, DatedSettings dated,
                LocalDate today, Integer grace, List<String> comments) {
            return of(claim, others, log, dated, today, grace, comments, List.of());
        }

        /** The claim's view, finding the claim a correction corrects among `others`, with its status log
         *  (one line per status it has had, oldest first), and the floor and late percent in force on its
         *  date (from `dated`; null when not given), and whether it is deferred on the sheet's `today` with
         *  the date it was last deferred until (null when never deferred). */
        public static ClaimView of(Claim claim, List<Claim> others, List<String> log, DatedSettings dated,
                LocalDate today, Integer grace, List<String> comments, List<String> lines) {
            // a voided claim keeps showing the deferral it was voided under (it counts in no total either way)
            boolean deferred = claim.isDeferredOn(today) || (claim.getStatus() == ClaimStatus.VOID
                    && !claim.isStated() && claim.getDeferredUntil() != null && today != null && today.isBefore(claim.getDeferredUntil()));
            return new ClaimView(claim.getId(), claim.getPersonId(), claim.getAmount().toPlainString(),
                    claim.getDate().toString(), claim.getNote(), claim.getStatus().name(),
                    claim.getNumber(),
                    claim.getSettledDue() == null ? null : claim.getSettledDue().setScale(2).toPlainString(),
                    claim.getOpenedBy(), claim.isStated(),
                    claim.getStatedDue() == null ? null : claim.getStatedDue().setScale(2).toPlainString(),
                    claim.getCorrects(), RollupService.roundingDate(claim, others).toString(),
                    claim.getDueBy().toString(), log,
                    dated == null ? null
                            : dated.floor(claim.getSheetId(), claim.getDate()).setScale(2).toPlainString(),
                    dated == null ? null
                            : dated.latePct(claim.getSheetId(), claim.getDate()).setScale(2).toPlainString(),
                    deferred, claim.getDeferredUntil() == null ? null : claim.getDeferredUntil().toString(),
                    claim.getProofs(),
                    dated == null ? null
                            : dated.history(claim.getSheetId(), DatedSettings.LATE_PCT).stream()
                                    .map(st -> new LateStep(st.from().toString(),
                                            st.value() == null ? "0.00"
                                                    : new java.math.BigDecimal(st.value()).setScale(2).toPlainString()))
                                    .toList(),
                    claim.getSplitFrom(), claim.getLockedBy(), claim.isLateEntry(),
                    claim.getReminded() == null ? null : claim.getReminded().toString(), grace,
                    claim.getRef(), claim.getTags(), claim.getVoidReason(), comments, claim.getEditedBy(),
                    claim.getSettleBatch(), lines,
                    dated == null ? null
                            : dated.rounding(claim.getSheetId(), RollupService.roundingDate(claim, others)),
                    claim.getAddedMark(),
                    claim.getReviewDay() == null ? null : claim.getReviewDay().toString(), claim.isWaived(),
                    claim.getProofs(ProofKind.RECEIPT), claim.getProofs(ProofKind.PHOTO), claim.isHeld(), List.of(),
                    claim.getReviewAssigned(),
                    claim.getPendingDay() == null ? null : claim.getPendingDay().toString());
        }
    }

    /** A bulk action on the selected claims, made by the signed-in user. */
    public record BulkRequest(@NotBlank @Size(max = 200) String user, @NotNull List<@NotNull Long> ids) {
    }

    private final ClaimService service;
    private final ClaimBulkService bulk;
    private final DatedSettings dated;

    public ClaimController(ClaimService service, ClaimBulkService bulk, DatedSettings dated) {
        this.dated = dated;
        this.service = service;
        this.bulk = bulk;
    }

    /** Open the selected claims in list order; reports how many were opened and how many refused. */
    @PostMapping("/claims/bulk-open")
    public ClaimBulkService.BulkResult bulkOpen(@PathVariable String sheetId, @Valid @RequestBody BulkRequest request) {
        return bulk.open(sheetId.trim(), request.user(), request.ids());
    }

    /** Settle the selected claims in list order; reports how many were settled (or made PENDING) and how
     *  many refused. */
    @PostMapping("/claims/bulk-settle")
    public ClaimBulkService.BulkSettleResult bulkSettle(@PathVariable String sheetId,
            @Valid @RequestBody BulkRequest request) {
        return bulk.settle(sheetId.trim(), request.user(), request.ids());
    }

    /** A bulk move of the selected claims to one person, made by the signed-in user. */
    public record BulkReassignRequest(@NotBlank @Size(max = 200) String user, @NotNull List<@NotNull Long> ids,
            @NotNull Long personId) {
    }

    /** Move the selected claims to the person in list order; reports how many were moved and how many
     *  refused. */
    @PostMapping("/claims/bulk-reassign")
    public ClaimBulkService.BulkReassignResult bulkReassign(@PathVariable String sheetId,
            @Valid @RequestBody BulkReassignRequest request) {
        return bulk.reassign(sheetId.trim(), request.user(), request.ids(), request.personId());
    }

    /** A bulk re-date of the selected claims to one date (YYYY-MM-DD; blank is the sheet's today). */
    public record BulkRedateRequest(@NotBlank @Size(max = 200) String user, @NotNull List<@NotNull Long> ids,
            @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2})?\\s*") String date) {

        LocalDate dateValue() {
            if (date == null || date.isBlank()) {
                return null;
            }
            try {
                return LocalDate.parse(date.trim());
            } catch (DateTimeParseException e) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Not a date: " + date);
            }
        }
    }

    /** Re-date the selected claims in list order; reports how many were re-dated and how many refused. */
    @PostMapping("/claims/bulk-redate")
    public ClaimBulkService.BulkRedateResult bulkRedate(@PathVariable String sheetId,
            @Valid @RequestBody BulkRedateRequest request) {
        return bulk.redate(sheetId.trim(), request.user(), request.ids(), request.dateValue());
    }

    /** A bulk void of the selected claims, with the reason chosen from the sheet's list (blank or absent: none). */
    public record BulkVoidRequest(@NotBlank @Size(max = 200) String user, @NotNull List<@NotNull Long> ids,
            @Size(max = 200) String reason) {
    }

    /** Void the selected claims in list order; reports how many were voided and how many refused. */
    @PostMapping("/claims/bulk-void")
    public ClaimBulkService.BulkVoidResult bulkVoid(@PathVariable String sheetId,
            @Valid @RequestBody BulkVoidRequest request) {
        return bulk.voidAll(sheetId.trim(), request.user(), request.ids(), request.reason());
    }

    /** A claim just changed, with its status log. */
    private ClaimView view(Claim claim) {
        return ClaimView.of(claim, List.of(), service.log(claim.getSheetId(), claim.getId()), dated,
                service.today(claim.getSheetId()), service.graces(claim.getSheetId(), List.of(claim)).get(claim.getId()),
                service.comments(claim.getSheetId(), claim.getId()), service.lines(claim.getSheetId(), claim.getId()))
                .withShares(service.shares(claim.getSheetId()).getOrDefault(claim.getId(), List.of()));
    }

    /** Every tag ever used on the sheet, sorted. */
    @GetMapping("/tags")
    public List<String> tags(@PathVariable String sheetId) {
        return service.tags(sheetId.trim());
    }

    /** The sheet's claims, newest first. */
    @GetMapping("/claims")
    public List<ClaimView> list(@PathVariable String sheetId) {
        List<Claim> all = service.list(sheetId.trim());
        Map<Long, List<String>> logs = service.logs(sheetId.trim());
        LocalDate today = service.today(sheetId.trim());
        Map<Long, Integer> graces = service.graces(sheetId.trim(), all);
        Map<Long, List<String>> comments = service.comments(sheetId.trim());
        Map<Long, List<String>> lines = service.lines(sheetId.trim());
        Map<Long, List<ClaimView.Share>> shares = service.shares(sheetId.trim());
        return all.stream()
                .map(c -> ClaimView.of(c, all, logs.getOrDefault(c.getId(), List.of()), dated, today,
                        graces.get(c.getId()), comments.getOrDefault(c.getId(), List.of()),
                        lines.getOrDefault(c.getId(), List.of()))
                        .withShares(shares.getOrDefault(c.getId(), List.of()))).toList();
    }

    /** The claim's timeline: its audit lines, newest first, as the file holds them. */
    @GetMapping("/claims/{id}/timeline")
    public List<String> timeline(@PathVariable String sheetId, @PathVariable Long id) {
        return service.timeline(sheetId.trim(), id);
    }

    @PostMapping("/people/{personId}/claims")
    @ResponseStatus(HttpStatus.CREATED)
    public ClaimView add(@PathVariable String sheetId, @PathVariable Long personId,
            @Valid @RequestBody ClaimRequest request) {
        return view(service.add(sheetId.trim(), request.user(), personId, request.amountValue(),
                request.dateValue(), request.noteValue(), request.correctsValue(), request.ref(), request.tags()));
    }

    @PutMapping("/claims/{id}")
    public ClaimView update(@PathVariable String sheetId, @PathVariable Long id,
            @Valid @RequestBody ClaimRequest request) {
        return view(service.update(sheetId.trim(), request.user(), id, request.amountValue(),
                request.dateValue(), request.noteValue(), request.correctsValue(), request.ref(), request.tags()));
    }

    /** Open a DRAFT claim's editor, locking it for every other user. */
    @PostMapping("/claims/{id}/lock")
    public ClaimView lock(@PathVariable String sheetId, @PathVariable Long id,
            @Valid @RequestBody StatusRequest request) {
        return view(service.lock(sheetId.trim(), request.user(), id));
    }

    /** Cancel a claim's editor, releasing the user's lock on it. */
    @PostMapping("/claims/{id}/unlock")
    public ClaimView unlock(@PathVariable String sheetId, @PathVariable Long id,
            @Valid @RequestBody StatusRequest request) {
        return view(service.unlock(sheetId.trim(), request.user(), id));
    }

    /** Open a DRAFT claim. */
    @PostMapping("/claims/{id}/open")
    public ClaimView open(@PathVariable String sheetId, @PathVariable Long id,
            @Valid @RequestBody StatusRequest request) {
        return view(service.changeStatus(sheetId.trim(), request.user(), id, ClaimStatus.OPEN));
    }

    /** Delete a DRAFT claim (it becomes DELETED). */
    @PostMapping("/claims/{id}/delete")
    public ClaimView delete(@PathVariable String sheetId, @PathVariable Long id,
            @Valid @RequestBody StatusRequest request) {
        return view(service.delete(sheetId.trim(), request.user(), id));
    }

    /** Restore a DELETED claim to DRAFT, on the sheet-today it was deleted. */
    @PostMapping("/claims/{id}/restore")
    public ClaimView restore(@PathVariable String sheetId, @PathVariable Long id,
            @Valid @RequestBody StatusRequest request) {
        return view(service.restore(sheetId.trim(), request.user(), id));
    }

    /** Settle an OPEN claim; refused for the user who opened it. A clerk's settle of a claim due above
     *  the clerk limit makes it PENDING, for a steward to approve or reject. */
    @PostMapping("/claims/{id}/settle")
    public ClaimView settle(@PathVariable String sheetId, @PathVariable Long id,
            @Valid @RequestBody SettleRequest request) {
        return view(service.settle(sheetId.trim(), request.user(), id, request.onValue()));
    }

    /** Re-settle a SETTLED claim at the figure it would have today as an open claim; only a steward may. */
    @PostMapping("/claims/{id}/resettle")
    public ClaimView resettle(@PathVariable String sheetId, @PathVariable Long id,
            @Valid @RequestBody StatusRequest request) {
        return view(service.resettle(sheetId.trim(), request.user(), id));
    }

    /** Review a REVIEW claim (it is OPEN, numbered then); only a steward may. */
    @PostMapping("/claims/{id}/review")
    public ClaimView review(@PathVariable String sheetId, @PathVariable Long id,
            @Valid @RequestBody StatusRequest request) {
        return view(service.review(sheetId.trim(), request.user(), id));
    }

    /** A rejection of a PENDING claim, made by the signed-in user, with its reason. */
    public record RejectRequest(@NotBlank @Size(max = 200) String user, @Size(max = 200) String reason) {
    }

    /** Approve a PENDING claim (it is SETTLED); only a steward who did not open it may. */
    @PostMapping("/claims/{id}/approve")
    public ClaimView approve(@PathVariable String sheetId, @PathVariable Long id,
            @Valid @RequestBody StatusRequest request) {
        return view(service.approve(sheetId.trim(), request.user(), id));
    }

    /** Reject a PENDING claim with a reason (it is OPEN again); only a steward may. */
    @PostMapping("/claims/{id}/reject")
    public ClaimView reject(@PathVariable String sheetId, @PathVariable Long id,
            @Valid @RequestBody RejectRequest request) {
        return view(service.reject(sheetId.trim(), request.user(), id, request.reason()));
    }

    /** Remind an OPEN or PENDING claim, once per sheet-today. */
    @PostMapping("/claims/{id}/remind")
    public ClaimView remind(@PathVariable String sheetId, @PathVariable Long id,
            @Valid @RequestBody StatusRequest request) {
        return view(service.remind(sheetId.trim(), request.user(), id));
    }

    /** A deferral of an OPEN claim, made by the signed-in user, until a date (YYYY-MM-DD) after the sheet's today. */
    public record DeferRequest(@NotBlank @Size(max = 200) String user,
            @NotBlank @Pattern(regexp = "\\s*\\d{4}-\\d{2}-\\d{2}\\s*") String until) {

        LocalDate untilValue() {
            try {
                return LocalDate.parse(until.trim());
            } catch (DateTimeParseException e) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Not a date: " + until);
            }
        }
    }

    /** Defer an OPEN claim until a date after the sheet's today. */
    @PostMapping("/claims/{id}/defer")
    public ClaimView defer(@PathVariable String sheetId, @PathVariable Long id,
            @Valid @RequestBody DeferRequest request) {
        return view(service.defer(sheetId.trim(), request.user(), id, request.untilValue()));
    }

    /** A re-date of an OPEN or PENDING claim, made by the signed-in user, to a new date (YYYY-MM-DD). */
    public record RedateRequest(@NotBlank @Size(max = 200) String user,
            @NotBlank @Pattern(regexp = "\\s*\\d{4}-\\d{2}-\\d{2}\\s*") String date) {

        LocalDate dateValue() {
            try {
                return LocalDate.parse(date.trim());
            } catch (DateTimeParseException e) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Not a date: " + date);
            }
        }
    }

    /** Set a DRAFT, OPEN or PENDING claim's due-by directly; only a steward may. */
    @PostMapping("/claims/{id}/due-by")
    public ClaimView setDueBy(@PathVariable String sheetId, @PathVariable Long id,
            @Valid @RequestBody RedateRequest request) {
        return view(service.setDueBy(sheetId.trim(), request.user(), id, request.dateValue()));
    }

    /** Re-date an OPEN or PENDING claim; only a steward may. */
    @PostMapping("/claims/{id}/redate")
    public ClaimView redate(@PathVariable String sheetId, @PathVariable Long id,
            @Valid @RequestBody RedateRequest request) {
        return view(service.redate(sheetId.trim(), request.user(), id, request.dateValue()));
    }

    /** Waive an OPEN or PENDING claim's late charge; only a steward may, and only once. */
    @PostMapping("/claims/{id}/waive")
    public ClaimView waive(@PathVariable String sheetId, @PathVariable Long id,
            @Valid @RequestBody StatusRequest request) {
        return view(service.waive(sheetId.trim(), request.user(), id));
    }

    /** Assigning a REVIEW claim's review to a user, by the signed-in user. */
    public record AssignReviewRequest(@NotBlank @Size(max = 200) String user, @Size(max = 200) String assignee) {
    }

    /** Assign a REVIEW claim's review to a user; only a steward may, and not to a blank user. */
    @PostMapping("/claims/{id}/assign-review")
    public ClaimView assignReview(@PathVariable String sheetId, @PathVariable Long id,
            @Valid @RequestBody AssignReviewRequest request) {
        return view(service.assignReview(sheetId.trim(), request.user(), id, request.assignee()));
    }

    /** Hold an OPEN or PENDING claim, or release it when held; refused for any other status. */
    @PostMapping("/claims/{id}/hold")
    public ClaimView hold(@PathVariable String sheetId, @PathVariable Long id,
            @Valid @RequestBody StatusRequest request) {
        return view(service.toggleHold(sheetId.trim(), request.user(), id));
    }

    /** A share of a claim, given by the signed-in user: the person to hold it and their percent of the
     *  claim's due (a number with up to two decimals). */
    public record ShareRequest(@NotBlank @Size(max = 200) String user, @NotNull Long personId,
            @NotNull @Pattern(regexp = "\\s*\\d{1,3}(\\.\\d{1,2})?\\s*") String share) {

        BigDecimal shareValue() {
            return new BigDecimal(share.trim()).setScale(2);
        }
    }

    /** Share a claim with another person on the sheet; refused for the claim's own person, a person
     *  already holding a share, a share not more than 0.00, shares totalling more than 100.00, or a
     *  SETTLED, VOID or DELETED claim. */
    @PostMapping("/claims/{id}/share")
    public ClaimView share(@PathVariable String sheetId, @PathVariable Long id,
            @Valid @RequestBody ShareRequest request) {
        return view(service.share(sheetId.trim(), request.user(), id, request.personId(), request.shareValue()));
    }

    /** Raise a claim's proofs count by one; refused for a SETTLED or VOID claim or one in a closed period. */
    @PostMapping("/claims/{id}/proof")
    public ClaimView addProof(@PathVariable String sheetId, @PathVariable Long id,
            @Valid @RequestBody ProofRequest request) {
        return view(service.addProof(sheetId.trim(), request.user(), id, ProofKind.of(request.kind())));
    }

    /** A proof to add: its kind, receipt or photo (left out: none chosen, a receipt). */
    public record ProofRequest(@NotBlank @Size(max = 200) String user,
            @jakarta.validation.constraints.Pattern(regexp = "receipt|photo") String kind) {
    }

    /** A comment on a claim, written by the signed-in user. */
    public record CommentRequest(@NotBlank @Size(max = 200) String user, @Size(max = 1000) String text) {
    }

    /** Comment a claim; an empty comment is refused. */
    @PostMapping("/claims/{id}/comment")
    public ClaimView comment(@PathVariable String sheetId, @PathVariable Long id,
            @Valid @RequestBody CommentRequest request) {
        return view(service.comment(sheetId.trim(), request.user(), id, request.text()));
    }

    /** A line added to a claim by the signed-in user: a label, a quantity (a whole number, at least 1)
     *  and a unit amount (a number with up to two decimals). */
    public record LineRequest(@NotBlank @Size(max = 200) String user, @NotBlank @Size(max = 200) String label,
            @NotNull @Pattern(regexp = "\\s*\\d{1,9}\\s*") String qty,
            @NotNull @Pattern(regexp = "\\s*\\d{1,15}(\\.\\d{1,2})?\\s*") String unit) {

        int qtyValue() {
            return Integer.parseInt(qty.trim());
        }

        BigDecimal unitValue() {
            return new BigDecimal(unit.trim()).setScale(2);
        }
    }

    /** Add a line to a DRAFT claim; its amount becomes its lines added up. */
    @PostMapping("/claims/{id}/lines")
    public ClaimView addLine(@PathVariable String sheetId, @PathVariable Long id,
            @Valid @RequestBody LineRequest request) {
        return view(service.addLine(sheetId.trim(), request.user(), id, request.label(), request.qtyValue(),
                request.unitValue()));
    }

    /** A move of a claim to another person on the sheet, made by the signed-in user. */
    public record ReassignRequest(@NotBlank @Size(max = 200) String user, @NotNull Long personId) {
    }

    /** Move a DRAFT, OPEN or PENDING claim to another person; only a steward may. */
    @PostMapping("/claims/{id}/reassign")
    public ClaimView reassign(@PathVariable String sheetId, @PathVariable Long id,
            @Valid @RequestBody ReassignRequest request) {
        return view(service.reassign(sheetId.trim(), request.user(), id, request.personId()));
    }

    /** A void by the signed-in user, with the reason chosen from the sheet's list (blank or absent: none). */
    public record VoidRequest(@NotBlank @Size(max = 200) String user, @Size(max = 200) String reason) {
    }

    /** Void a DRAFT, OPEN or PENDING claim; while the sheet has void reasons, it needs one of them. */
    @PostMapping("/claims/{id}/void")
    public ClaimView voidClaim(@PathVariable String sheetId, @PathVariable Long id,
            @Valid @RequestBody VoidRequest request) {
        return view(service.changeStatus(sheetId.trim(), request.user(), id, ClaimStatus.VOID, request.reason()));
    }

    /** A split of an OPEN claim, made by the signed-in user: the amount to split off. */
    public record SplitRequest(@NotBlank @Size(max = 200) String user,
            @NotNull @Pattern(regexp = "\\s*\\d{1,15}(\\.\\d{1,2})?\\s*") String amount) {

        BigDecimal amountValue() {
            return new BigDecimal(amount.trim()).setScale(2);
        }
    }

    /** Split an OPEN claim: the new claim with the split-off amount. */
    @PostMapping("/claims/{id}/split")
    @ResponseStatus(HttpStatus.CREATED)
    public ClaimView split(@PathVariable String sheetId, @PathVariable Long id,
            @Valid @RequestBody SplitRequest request) {
        return view(service.split(sheetId.trim(), request.user(), id, request.amountValue()).added());
    }

    /** Part-settle an OPEN claim: the amount is split off and the new claim settled at once. */
    @PostMapping("/claims/{id}/settle-part")
    @ResponseStatus(HttpStatus.CREATED)
    public ClaimView settlePart(@PathVariable String sheetId, @PathVariable Long id,
            @Valid @RequestBody SplitRequest request) {
        return view(service.partSettle(sheetId.trim(), request.user(), id, request.amountValue()).added());
    }
}
