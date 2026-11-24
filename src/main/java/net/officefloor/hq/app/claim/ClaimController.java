package net.officefloor.hq.app.claim;

import java.util.Comparator;
import net.officefloor.hq.app.history.AsOf;
import net.officefloor.hq.app.history.HistoryService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheetId}")
public class ClaimController {

    /** A claim as entered: an amount with up to two decimals; a null date is the sheet's today; the
     *  note may be empty. A negative amount is a correction and names in {@code corrects} the number
     *  of the person's settled claim it corrects. */
    public record ClaimRequest(
            @NotBlank @Size(max = 200) String user,
            @NotNull @Digits(integer = 12, fraction = 2) BigDecimal amount,
            LocalDate date,
            @Size(max = 1000) String note,
            @Size(max = 250) String corrects,
            @Size(max = 200) String ref,
            @Size(max = 1000) String tags) {
    }

    /** A claim as the screen sees it; {@code amount} is a string with exactly two decimals;
     *  {@code settledDue} is the due fixed at settling (two decimals), or null while the due is live;
     *  {@code openedBy} is the user who opened the claim (kept when it is voided), or null for a draft;
     *  {@code editedBy} is the user who last edited the claim, or null when never edited;
     *  {@code stated} is whether the person's last statement bound it, to {@code statedDue} (two
     *  decimals, or null when it had no figure), with the late charge {@code statedLate} it bore as
     *  shown then (two decimals, or null). */
    public record ClaimView(long id, long personId, String amount, LocalDate date, String note, ClaimStatus status,
            String number, String settledDue, String openedBy, boolean stated, String statedDue, String corrects,
            LocalDate dueBy, List<LogLine> log, boolean deferred, LocalDate deferredUntil, int proofs,
            String splitFrom, String lockedBy, boolean lateEntry, LocalDate remindedOn, String ref,
            List<String> tags, String voidReason, List<CommentLine> comments, String editedBy,
            Long settleBatch, List<LineView> lines, Long added, boolean waived, String statedLate,
            int proofReceipts, int proofPhotos, boolean held, List<ShareView> shares,
            String reviewAssignee) {
        /** {@code deferred} is whether the claim's deferral date is still after the sheet's
         *  {@code today} (whatever its status since) and the claim is not bound by a statement, and
         *  {@code deferredUntil} the date it was last deferred until (null when never deferred). */
        static ClaimView of(Claim c, List<ClaimLogEntry> log, List<ClaimComment> comments, LocalDate today) {
            return of(c, log, comments, List.of(), today);
        }

        static ClaimView of(Claim c, List<ClaimLogEntry> log, List<ClaimComment> comments, List<ClaimLine> lines,
                LocalDate today) {
            boolean deferred = !c.isStated() && c.getDeferredUntil() != null && today != null && today.isBefore(c.getDeferredUntil());
            return new ClaimView(c.getId(), c.getPersonId(),
                    c.getAmount().setScale(2, RoundingMode.UNNECESSARY).toPlainString(), c.getDate(), c.getNote(),
                    c.getStatus(), c.getNumber(),
                    c.getSettledDue() == null ? null : c.getSettledDue().setScale(2, RoundingMode.UNNECESSARY).toPlainString(),
                    c.getOpenedBy(), c.isStated(),
                    c.getStatedDue() == null ? null : c.getStatedDue().setScale(2, RoundingMode.UNNECESSARY).toPlainString(),
                    c.getCorrects(), c.getDueBy(), log.stream().map(LogLine::of).toList(),
                    deferred, c.getDeferredUntil(), c.getProofs(), c.getSplitFrom(),
                    c.getLockedBy(), c.isLateEntry(), c.getRemindedOn(), c.getRef(),
                    c.getTags() == null ? List.of() : List.of(c.getTags().split(",")), c.getVoidReason(),
                    comments.stream().map(CommentLine::of).toList(), c.getEditedBy(),
                    c.getSettleBatch(), lines.stream().map(LineView::of).toList(), c.getAddedStamp(), c.isWaived(),
                    c.getStatedLate() == null ? null : c.getStatedLate().setScale(2, RoundingMode.UNNECESSARY).toPlainString(),
                    c.getProofReceipts(), c.getProofPhotos(), c.isHeld(),
                    c.getShareList().stream().map(ShareView::of).toList(), c.getReviewAssignee());
        }
    }

    /** A holder of a part of a claim: the person and their share (two decimals). */
    public record ShareView(long personId, String share) {
        static ShareView of(Claim.Share s) {
            return new ShareView(s.personId(), s.share().setScale(2, RoundingMode.UNNECESSARY).toPlainString());
        }
    }

    /** A share of a claim given to another person on the sheet. */
    public record ShareRequest(@NotBlank @Size(max = 200) String user, @NotNull Long personId,
            @NotNull @Digits(integer = 3, fraction = 2) BigDecimal share) {
    }

    /** A line of a claim: its label, quantity and unit amount (two decimals). */
    public record LineView(String label, int qty, String unit) {
        static LineView of(ClaimLine l) {
            return new LineView(l.getLabel(), l.getQty(), l.getUnit().setScale(2, RoundingMode.UNNECESSARY).toPlainString());
        }
    }

    /** A line added to a draft claim, as typed: the server checks the quantity and unit amount. */
    public record LineRequest(@NotBlank @Size(max = 200) String user, @Size(max = 200) String label,
            @Size(max = 50) String qty, @Size(max = 50) String unit) {
    }

    /** A line of a claim's status log: the status, who gave it, the sheet's today then, and the
     *  claim's due as it was then (two decimals, or null when n/a). */
    public record LogLine(ClaimStatus status, String by, LocalDate on, String due) {
        static LogLine of(ClaimLogEntry e) {
            return new LogLine(e.getStatus(), e.getChangedBy(), e.getChangedOn(),
                    e.getDue() == null ? null : e.getDue().setScale(2, RoundingMode.UNNECESSARY).toPlainString());
        }
    }

    /** A comment on a claim: who wrote it, the sheet's today then, and its text. */
    public record CommentLine(String by, LocalDate on, String text) {
        static CommentLine of(ClaimComment c) {
            return new CommentLine(c.getWrittenBy(), c.getWrittenOn(), c.getText());
        }
    }

    /** A claim as the screen sees it, with its status log and comments. */
    private ClaimView view(String sheetId, Claim c) {
        return ClaimView.of(c, service.logOf(sheetId, c.getId()), service.commentsOf(sheetId, c.getId()),
                service.linesOf(sheetId, c.getId()), service.today(sheetId));
    }

    /** A comment written on a claim. */
    public record CommentRequest(@NotBlank @Size(max = 200) String user, @Size(max = 1000) String text) {
    }

    /** A status change: the status the claim is to move to; a void names its reason from the
     *  sheet's list (null for none). */
    public record StatusRequest(@NotBlank @Size(max = 200) String user, @NotNull ClaimStatus status,
            @Size(max = 200) String voidReason, LocalDate settleOn) {
    }

    /** A steward's approval of a PENDING claim. */
    public record ApproveRequest(@NotBlank @Size(max = 200) String user) {
    }

    /** A steward's rejection of a PENDING claim, with the reason for it. */
    public record RejectRequest(@NotBlank @Size(max = 200) String user, @NotBlank @Size(max = 500) String reason) {
    }

    /** A steward's re-settling of a SETTLED claim. */
    public record ResettleRequest(@NotBlank @Size(max = 200) String user) {
    }

    /** A steward's move of a claim to another person on the sheet. */
    public record ReassignRequest(@NotBlank @Size(max = 200) String user, @NotNull Long personId) {
    }

    /** Who opens or cancels a claim's editor. */
    public record EditorRequest(@NotBlank @Size(max = 200) String user) {
    }

    /** A deferral of an OPEN claim to a date after the sheet's today. */
    public record DeferRequest(@NotBlank @Size(max = 200) String user, @NotNull LocalDate until) {
    }

    /** A steward's re-dating of an OPEN or PENDING claim. */
    /** Holding or releasing a claim. */
    public record HoldRequest(@NotBlank @Size(max = 200) String user) {
    }

    /** A steward's waiver of a claim's late charge. */
    public record WaiveRequest(@NotBlank @Size(max = 200) String user) {
    }

    public record DueByRequest(@NotBlank @Size(max = 200) String user, @NotNull LocalDate dueBy) {
    }

    public record RedateRequest(@NotBlank @Size(max = 200) String user, @NotNull LocalDate date) {
    }

    /** A proof added to a claim. */
    public record ProofRequest(@NotBlank @Size(max = 200) String user, @Size(max = 20) String kind) {
    }

    /** A reminder written for an OPEN or PENDING claim. */
    public record RemindRequest(@NotBlank @Size(max = 200) String user) {
    }

    /** A claim in REVIEW assigned to a user. */
    public record AssignReviewRequest(@NotBlank @Size(max = 200) String user, @Size(max = 200) String assignee) {
    }

    /** A split of an amount off an OPEN claim into a new OPEN claim. */
    public record SplitRequest(@NotBlank @Size(max = 200) String user,
            @NotNull @Digits(integer = 12, fraction = 2) BigDecimal amount) {
    }

    private final ClaimService service;
    private final AsOf asOf;
    private final HistoryService history;
    private final SheetTagService sheetTags;

    public ClaimController(ClaimService service, AsOf asOf, HistoryService history, SheetTagService sheetTags) {
        this.sheetTags = sheetTags;
        this.service = service;
        this.asOf = asOf;
        this.history = history;
    }

    /** Every claim on the sheet, newest first. */
    @GetMapping("/claims")
    public List<ClaimView> list(@PathVariable String sheetId) {
        String id = sheetId.trim();
        Map<Long, List<ClaimLogEntry>> logs = service.logs(id);
        Map<Long, List<ClaimComment>> comments = service.comments(id);
        Map<Long, List<ClaimLine>> lines = service.lines(id);
        LocalDate day = asOf.date().orElse(null);
        if (day != null) {
            // As of a day: each claim as it stood then, with the log lines given by then.
            return history.listAsOf(id, Claim.class, day).stream()
                    .sorted(Comparator.comparing(Claim::getListSeq, Comparator.nullsFirst(Comparator.reverseOrder()))
                            .thenComparing(Claim::getId, Comparator.reverseOrder()))
                    .map(c -> ClaimView.of(c, logs.getOrDefault(c.getId(), List.of()).stream()
                            .filter(e -> !e.getChangedOn().isAfter(day)).toList(),
                            comments.getOrDefault(c.getId(), List.of()).stream()
                            .filter(e -> !e.getWrittenOn().isAfter(day)).toList(),
                            lines.getOrDefault(c.getId(), List.of()), day))
                    .toList();
        }
        LocalDate today = service.today(id);
        return service.list(id).stream()
                .map(c -> ClaimView.of(c, logs.getOrDefault(c.getId(), List.of()),
                        comments.getOrDefault(c.getId(), List.of()), lines.getOrDefault(c.getId(), List.of()),
                        today)).toList();
    }

    @PostMapping("/people/{personId}/claims")
    @ResponseStatus(HttpStatus.CREATED)
    public ClaimView add(@PathVariable String sheetId, @PathVariable long personId,
            @Valid @RequestBody ClaimRequest request) {
        return view(sheetId.trim(), service.add(sheetId.trim(), request.user().trim(), personId,
                request.amount(), request.date(), request.note(), correctsOf(request.corrects()), request.ref(), request.tags()));
    }

    @PutMapping("/claims/{id}")
    public ClaimView update(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody ClaimRequest request) {
        return view(sheetId.trim(), service.update(sheetId.trim(), request.user().trim(), id, request.amount(), request.date(), request.note(),
                correctsOf(request.corrects()), request.ref(), request.tags()));
    }

    /** Every tag ever used on the sheet, sorted. */
    @GetMapping("/tags")
    public List<String> tags(@PathVariable String sheetId) {
        return sheetTags.list(sheetId.trim());
    }

    /** The number a correction names, trimmed; blank names none. */
    private static String correctsOf(String corrects) {
        return corrects == null || corrects.isBlank() ? null : corrects.trim();
    }

    /** Open a claim's editor, locking the claim for the user; refused (403/409/423) when the
     *  claim cannot be edited or another user's editor locks it. */
    @PostMapping("/claims/{id}/lock")
    public ClaimView lock(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody EditorRequest request) {
        return view(sheetId.trim(), service.lock(sheetId.trim(), request.user().trim(), id));
    }

    /** Cancel a claim's editor, releasing the user's lock on the claim. */
    @PostMapping("/claims/{id}/unlock")
    public ClaimView unlock(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody EditorRequest request) {
        return view(sheetId.trim(), service.unlock(sheetId.trim(), request.user().trim(), id));
    }

    /** Move a claim to a new status; a change the claim's status does not allow is refused (409). */
    @PostMapping("/claims/{id}/status")
    public ClaimView changeStatus(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody StatusRequest request) {
        return view(sheetId.trim(), service.changeStatus(sheetId.trim(), request.user().trim(), id, request.status(), request.voidReason(), request.settleOn()));
    }

    /** Delete a DRAFT claim (it becomes DELETED); refused (409) otherwise. */
    @PostMapping("/claims/{id}/delete")
    public ClaimView delete(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody EditorRequest request) {
        return view(sheetId.trim(), service.delete(sheetId.trim(), request.user().trim(), id));
    }

    /** Restore a DELETED claim to DRAFT on the sheet-today it was deleted; refused (409) otherwise. */
    @PostMapping("/claims/{id}/restore")
    public ClaimView restore(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody EditorRequest request) {
        return view(sheetId.trim(), service.restore(sheetId.trim(), request.user().trim(), id));
    }

    /** A steward approves a PENDING claim (it becomes SETTLED); refused (403/409) otherwise. */
    @PostMapping("/claims/{id}/approve")
    public ClaimView approve(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody ApproveRequest request) {
        return view(sheetId.trim(), service.approve(sheetId.trim(), request.user().trim(), id));
    }

    /** A steward reviews a claim in REVIEW (it becomes OPEN, with its number); refused (403/409) otherwise. */
    @PostMapping("/claims/{id}/review")
    public ClaimView review(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody ApproveRequest request) {
        return view(sheetId.trim(), service.review(sheetId.trim(), request.user().trim(), id));
    }

    /** A steward assigns a claim in REVIEW to a user; refused (400/403/409) otherwise. */
    @PostMapping("/claims/{id}/assign-review")
    public ClaimView assignReview(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody AssignReviewRequest request) {
        return view(sheetId.trim(), service.assignReview(sheetId.trim(), request.user().trim(), id,
                request.assignee()));
    }

    /** A steward rejects a PENDING claim with a reason (it is OPEN again); refused (403/409) otherwise. */
    @PostMapping("/claims/{id}/reject")
    public ClaimView reject(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody RejectRequest request) {
        return view(sheetId.trim(), service.reject(sheetId.trim(), request.user().trim(), id, request.reason().trim()));
    }

    /** A steward moves a DRAFT, OPEN or PENDING claim to another person; refused (403/409) otherwise. */
    @PostMapping("/claims/{id}/reassign")
    public ClaimView reassign(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody ReassignRequest request) {
        return view(sheetId.trim(), service.reassign(sheetId.trim(), request.user().trim(), id, request.personId()));
    }

    /** A steward re-settles a SETTLED claim at today's figure; refused (403/409) otherwise. */
    @PostMapping("/claims/{id}/resettle")
    public ClaimView resettle(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody ResettleRequest request) {
        return view(sheetId.trim(), service.resettle(sheetId.trim(), request.user().trim(), id));
    }

    /** Share a claim with another person; refused (409) as {@link ClaimService#share} says. */
    @PostMapping("/claims/{id}/share")
    public ClaimView share(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody ShareRequest request) {
        return view(sheetId.trim(), service.share(sheetId.trim(), request.user().trim(), id, request.personId(),
                request.share()));
    }

    /** Defer an OPEN claim to a date after the sheet's today; refused (409) otherwise. */
    @PostMapping("/claims/{id}/defer")
    public ClaimView defer(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody DeferRequest request) {
        return view(sheetId.trim(), service.defer(sheetId.trim(), request.user().trim(), id, request.until()));
    }

    /** A steward waives an OPEN or PENDING claim's late charge; refused (403/409) otherwise. */
    @PostMapping("/claims/{id}/waive")
    public ClaimView waive(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody WaiveRequest request) {
        return view(sheetId.trim(), service.waive(sheetId.trim(), request.user().trim(), id));
    }

    /** Hold or release an OPEN or PENDING claim; refused (409) otherwise. */
    @PostMapping("/claims/{id}/hold")
    public ClaimView hold(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody HoldRequest request) {
        return view(sheetId.trim(), service.toggleHold(sheetId.trim(), request.user().trim(), id));
    }

    /** A steward sets a DRAFT, OPEN or PENDING claim's due-by directly; refused (403/409) otherwise. */
    @PostMapping("/claims/{id}/due-by")
    public ClaimView setDueBy(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody DueByRequest request) {
        return view(sheetId.trim(), service.setDueBy(sheetId.trim(), request.user().trim(), id, request.dueBy()));
    }

    /** A steward re-dates an OPEN or PENDING claim; refused (403/409) otherwise. */
    @PostMapping("/claims/{id}/redate")
    public ClaimView redate(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody RedateRequest request) {
        return view(sheetId.trim(), service.redate(sheetId.trim(), request.user().trim(), id, request.date()));
    }

    /** Raise a claim's proofs count by one; refused (409) for a SETTLED or VOID claim or one in a closed period. */
    @PostMapping("/claims/{id}/proofs")
    public ClaimView addProof(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody ProofRequest request) {
        return view(sheetId.trim(), service.addProof(sheetId.trim(), request.user().trim(), id,
                request.kind() == null || request.kind().isBlank() ? null : request.kind().trim()));
    }

    /** Remind an OPEN or PENDING claim, once per sheet-today; refused (409) otherwise. */
    @PostMapping("/claims/{id}/remind")
    public ClaimView remind(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody RemindRequest request) {
        return view(sheetId.trim(), service.remind(sheetId.trim(), request.user().trim(), id));
    }

    /** Part-settle an OPEN claim: split an amount off and settle the new claim at once; the new
     *  claim is returned. A split or settle that would be refused refuses the whole action. */
    @PostMapping("/claims/{id}/settle-part")
    public ClaimView settlePart(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody SplitRequest request) {
        return view(sheetId.trim(), service.partSettle(sheetId.trim(), request.user().trim(), id, request.amount()));
    }

    /** Split an amount off an OPEN claim into a new OPEN claim; the new claim is returned. Refused
     *  (403/409) otherwise. */
    @PostMapping("/claims/{id}/split")
    @ResponseStatus(HttpStatus.CREATED)
    public ClaimView split(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody SplitRequest request) {
        return view(sheetId.trim(), service.split(sheetId.trim(), request.user().trim(), id, request.amount()));
    }

    /** Add a line to a draft claim; see {@link ClaimService#addLine}. */
    @PostMapping("/claims/{id}/lines")
    public ClaimView addLine(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody LineRequest request) {
        return view(sheetId.trim(), service.addLine(sheetId.trim(), request.user().trim(), id, request.label(),
                request.qty(), request.unit()));
    }

    /** Comment on a claim; a blank comment is refused (409). */
    @PostMapping("/claims/{id}/comments")
    public ClaimView addComment(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody CommentRequest request) {
        return view(sheetId.trim(), service.addComment(sheetId.trim(), request.user().trim(), id, request.text()));
    }
}
