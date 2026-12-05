package net.officefloor.hq.app.claim;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.settings.ViewerCounts;
import net.officefloor.hq.app.template.ClaimTemplateService;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The claims on a sheet. The signed-in name travels in the X-User header. */
@RestController
@RequestMapping("/api/sheets/{sheetId}")
@Validated
public class ClaimController {

    /** A claim as the screen shows it; the amount always carries two decimals; settledDue is the
     *  due fixed at settling (two decimals), null when none was fixed; stated is whether the person's
     *  latest statement bound it, and statedDue the figure it was bound to (null when n/a); log is
     *  each status it has had, oldest first; lockedBy is who has its editor open (null: no one); seq is
     *  where it stands in the order claims were added (a forward-only rate prices only later ones);
     *  reviewDay is the sheet's today when it last went to REVIEW (null: never); pendingDay is the sheet's
     *  today when it last went to PENDING (null: never). */
    public record ClaimView(long id, long personId, String amount, LocalDate date, String note,
            ClaimStatus status, String number, String settledDue, String openedBy, boolean stated,
            String statedDue, String corrects, LocalDate dueBy, List<LogLine> log, LocalDate deferredUntil,
            int proofs, int proofReceipts, int proofPhotos, String splitFrom, String lockedBy, boolean lateEntry,
            LocalDate remindedOn, String ref, String tags, String voidReason, List<CommentLine> comments,
            Integer batch, List<LineView> lines, Long seq, LocalDate reviewDay, boolean waived, boolean held,
            List<ShareView> shares, String reviewAssignee, LocalDate pendingDay) {
        static ClaimView of(Claim c, List<ClaimLogEntry> log, List<ClaimComment> comments, List<ClaimLine> lines,
                List<ClaimShare> shares) {
            return new ClaimView(c.getId(), c.getPersonId(), c.getAmount().toPlainString(), c.getDate(), c.getNote(),
                    c.getStatus(), c.getNumber(),
                    c.getSettledDue() == null ? null : c.getSettledDue().toPlainString(), c.getOpenedBy(),
                    c.isStated(), c.getStatedDue() == null ? null : c.getStatedDue().toPlainString(),
                    c.getCorrects(), c.getDueBy(), log.stream().map(LogLine::of).toList(), c.getDeferredUntil(),
                    c.getProofs(), c.getProofReceipts(), c.getProofPhotos(), c.getSplitFrom(), c.getLockedBy(), c.isLateEntry(),
                    c.getRemindedOn(), c.getRef() == null ? "" : c.getRef(),
                    c.getTags() == null ? "" : c.getTags(), c.getVoidReason(),
                    comments.stream().map(CommentLine::of).toList(), c.getSettleBatch(),
                    lines.stream().map(LineView::of).toList(), c.getAddedSeq(),
                    c.getReviewDay(), c.isWaived(), c.isHeld(), shares.stream().map(ShareView::of).toList(),
                    c.getReviewAssignee(), c.getPendingDay());
        }
    }

    /** A share of a claim: the person holding it and their share (two decimals). */
    public record ShareView(long personId, String share) {
        static ShareView of(ClaimShare s) {
            return new ShareView(s.getPersonId(), s.getShare().toPlainString());
        }
    }

    /** A share as the claim's row submits it: the person and their share (two decimals, more than 0.00). */
    public record ShareRequest(
            @NotNull Long personId,
            @NotNull @DecimalMin(value = "0.00", inclusive = false) @Digits(integer = 3, fraction = 2) BigDecimal share) {
    }

    /** Share a claim with another person on the sheet. */
    @PostMapping("/claims/{id}/shares")
    public ClaimView share(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader(name = "X-User", defaultValue = "") String user,
            @RequestBody @Valid ShareRequest request) {
        return view(service.share(sheetId, userOf(user), id, request.personId(), request.share()));
    }

    /** One line of a claim's status log: the status, who moved it there, the sheet's today then and the due then (or n/a). */
    public record LogLine(ClaimStatus status, String by, LocalDate on, String due) {
        static LogLine of(ClaimLogEntry e) {
            return new LogLine(e.getStatus(), e.getChangedBy(), e.getChangedOn(), e.getDue());
        }
    }

    /** A comment on a claim: who wrote it, the sheet's today then, and its text. */
    public record CommentLine(String by, LocalDate on, String text) {
        static CommentLine of(ClaimComment c) {
            return new CommentLine(c.getWrittenBy(), c.getWrittenOn(), c.getText());
        }
    }

    /** A line of a claim: its label, quantity and unit amount (two decimals). */
    public record LineView(String label, int qty, String unit) {
        static LineView of(ClaimLine l) {
            return new LineView(l.getLabel(), l.getQty(), l.getUnit().toPlainString());
        }
    }

    /** A line as the claim's row submits it: a label, a whole quantity of at least 1 and a unit amount (two decimals). */
    public record LineRequest(
            @NotBlank @Size(max = 200) String label,
            @NotNull @Min(1) @Max(1_000_000) Integer qty,
            @NotNull @DecimalMin("0.00") @Digits(integer = 11, fraction = 2) BigDecimal unit) {
    }

    /** A comment as the claim's row submits it (an empty one is refused). */
    public record CommentRequest(@Size(max = 1000) String text) {
    }

    /** A claim as the form submits it: an amount (up to two decimals; negative only for a
     *  correction), a date (blank for the sheet's today), a note (may be empty) and, for a
     *  correction, the number of the SETTLED claim of the same person it corrects. */
    public record ClaimRequest(
            @NotNull @Digits(integer = 13, fraction = 2) BigDecimal amount,
            LocalDate date,
            @Size(max = 1000) String note,
            @Size(max = 220) @Pattern(regexp = "[^\\s]+") String corrects,
            @Size(max = 200) String ref,
            @Size(max = 1000) String tags) {
    }

    /** A quick-add as the bar submits it: a person's name (required) and an amount. */
    public record QuickAddRequest(
            @NotBlank @Size(max = 200) String name,
            @NotNull @DecimalMin("0.00") @Digits(integer = 13, fraction = 2) BigDecimal amount) {
    }

    /** The claims a bulk action is asked for. */
    public record BulkRequest(@NotNull @Size(max = 10000) List<@NotNull Long> ids) {
    }

    /** How a bulk open went: how many claims opened and how many were refused. */
    public record BulkOpenView(int opened, int refused) {
    }

    private final ClaimService service;
    private final ClaimTemplateService templates;
    private final ClaimSettleAsOfService settleAsOf;

    public ClaimController(ClaimService service, ClaimTemplateService templates, ClaimSettleAsOfService settleAsOf) {
        this.service = service;
        this.templates = templates;
        this.settleAsOf = settleAsOf;
    }

    /** Every claim on the sheet, newest first. */
    @GetMapping("/claims")
    public List<ClaimView> list(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @RequestHeader(name = "X-User", defaultValue = "") String user) {
        List<Claim> claims = service.list(sheetId, userOf(user));
        Map<Long, List<ClaimLogEntry>> logs = service.logs(sheetId);
        Map<Long, List<ClaimComment>> comments = service.comments(sheetId);
        Map<Long, List<ClaimLine>> lines = service.lines(sheetId);
        Map<Long, List<ClaimShare>> shares = service.shares(sheetId);
        return claims.stream().map(c -> ClaimView.of(c, logs.getOrDefault(c.getId(), List.of()),
                comments.getOrDefault(c.getId(), List.of()), lines.getOrDefault(c.getId(), List.of()),
                shares.getOrDefault(c.getId(), List.of()))).toList();
    }

    @PostMapping("/people/{personId}/claims")
    public ClaimView add(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @PathVariable long personId,
            @RequestHeader(name = "X-User", defaultValue = "") String user,
            @RequestBody @Valid ClaimRequest request) {
        return view(service.add(sheetId, userOf(user), personId, request.amount(), request.date(), request.note(),
                request.corrects(), request.ref(), request.tags()));
    }

    /** A claim from a template, as the person's row submits it: the template's name. */
    public record FromTemplateRequest(@NotBlank @Size(max = 1000) String template) {
    }

    /** Add a DRAFT claim for a person with a template's amount and note as they are now, undated. */
    @PostMapping("/people/{personId}/claims/from-template")
    public ClaimView addFromTemplate(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @PathVariable long personId,
            @RequestHeader(name = "X-User", defaultValue = "") String user,
            @RequestBody @Valid FromTemplateRequest request) {
        return view(templates.addClaim(sheetId, userOf(user), personId, request.template()));
    }

    /** Quick-add a DRAFT claim for a person by name, adding the person (the sheet's default grade) when new. */
    @PostMapping("/quick-add")
    public ClaimView quickAdd(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @RequestHeader(name = "X-User", defaultValue = "") String user,
            @RequestBody @Valid QuickAddRequest request) {
        return view(service.quickAdd(sheetId, userOf(user), request.name(), request.amount()));
    }

    /** A paste of claims: lines of name,amount,date,note. */
    public record PasteRequest(@Size(max = 1_000_000) String text) {
    }

    /** How a paste went: how many claims it added. */
    public record PasteView(int added) {
    }

    /** Add a DRAFT claim per pasted line, all or none. */
    @PostMapping("/claims/paste")
    public PasteView paste(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @RequestHeader(name = "X-User", defaultValue = "") String user,
            @RequestBody @Valid PasteRequest request) {
        return new PasteView(service.paste(sheetId, userOf(user), request.text()));
    }

    @PutMapping("/claims/{id}")
    public ClaimView update(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader(name = "X-User", defaultValue = "") String user,
            @RequestBody @Valid ClaimRequest request) {
        return view(service.update(sheetId, userOf(user), id, request.amount(), request.date(), request.note(),
                request.corrects(), request.ref(), request.tags()));
    }

    /** An in-row change of a claim's amount. */
    public record AmountRequest(@NotNull @Digits(integer = 13, fraction = 2) BigDecimal amount) {
    }

    /** Change a DRAFT claim's amount in its row, by the claim form's rules. */
    @PutMapping("/claims/{id}/amount")
    public ClaimView updateAmount(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader(name = "X-User", defaultValue = "") String user,
            @RequestBody @Valid AmountRequest request) {
        return view(service.updateAmount(sheetId, userOf(user), id, request.amount()));
    }

    /** Open a claim's editor, locking the claim for every other user (409 for a claim that cannot be edited, 423 for one another user is editing). */
    @PostMapping("/claims/{id}/lock")
    public ClaimView lock(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader(name = "X-User", defaultValue = "") String user) {
        return view(service.lockForEdit(sheetId, userOf(user), id));
    }

    /** Close a claim's editor without saving: the user's lock on it is released. */
    @DeleteMapping("/claims/{id}/lock")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unlock(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader(name = "X-User", defaultValue = "") String user) {
        service.unlock(sheetId, userOf(user), id);
    }

    /** Open a DRAFT claim. */
    @PostMapping("/claims/{id}/open")
    public ClaimView open(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader(name = "X-User", defaultValue = "") String user) {
        return view(service.moveTo(sheetId, userOf(user), id, ClaimStatus.OPEN));
    }

    /** Open the selected claims together, in list order; a claim that cannot be opened is left as it is. */
    @ViewerCounts
    @PostMapping("/claims/bulk-open")
    public BulkOpenView bulkOpen(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @RequestHeader(name = "X-User", defaultValue = "") String user,
            @RequestBody @Valid BulkRequest request) {
        ClaimService.BulkResult r = service.bulkOpen(sheetId, userOf(user), request.ids());
        return new BulkOpenView(r.done(), r.refused());
    }

    /** A bulk reassignment: the claims to move and the person they move to. */
    public record BulkReassignRequest(@NotNull @Size(max = 10000) List<@NotNull Long> ids, @NotNull Long personId) {
    }

    /** How a bulk reassignment went: how many claims moved and how many were refused. */
    public record BulkReassignView(int reassigned, int refused) {
    }

    /** Move the selected claims to another person together, in list order; a claim that cannot be moved is left as it is. */
    @ViewerCounts
    @PostMapping("/claims/bulk-reassign")
    public BulkReassignView bulkReassign(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @RequestHeader(name = "X-User", defaultValue = "") String user,
            @RequestBody @Valid BulkReassignRequest request) {
        ClaimService.BulkResult r = service.bulkReassign(sheetId, userOf(user), request.ids(), request.personId());
        return new BulkReassignView(r.done(), r.refused());
    }

    /** A bulk re-date: the claims to re-date and their new date. */
    public record BulkRedateRequest(@NotNull @Size(max = 10000) List<@NotNull Long> ids, @NotNull LocalDate date) {
    }

    /** How a bulk re-date went: how many claims were re-dated and how many were refused. */
    public record BulkRedateView(int redated, int refused) {
    }

    /** Re-date the selected claims together, in list order; a claim that cannot be re-dated is left as it is. */
    @ViewerCounts
    @PostMapping("/claims/bulk-redate")
    public BulkRedateView bulkRedate(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @RequestHeader(name = "X-User", defaultValue = "") String user,
            @RequestBody @Valid BulkRedateRequest request) {
        ClaimService.BulkResult r = service.bulkRedate(sheetId, userOf(user), request.ids(), request.date());
        return new BulkRedateView(r.done(), r.refused());
    }

    /** A bulk void: the claims to void and the reason chosen from the sheet's list (none: null or blank). */
    public record BulkVoidRequest(@NotNull @Size(max = 10000) List<@NotNull Long> ids, @Size(max = 1000) String reason) {
    }

    /** How a bulk void went: how many claims were voided and how many were refused. */
    public record BulkVoidView(int voided, int refused) {
    }

    /** Void the selected claims together, in list order; a claim that cannot be voided is left as it is. */
    @ViewerCounts
    @PostMapping("/claims/bulk-void")
    public BulkVoidView bulkVoid(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @RequestHeader(name = "X-User", defaultValue = "") String user,
            @RequestBody @Valid BulkVoidRequest request) {
        ClaimService.BulkResult r = service.bulkVoid(sheetId, userOf(user), request.ids(), request.reason());
        return new BulkVoidView(r.done(), r.refused());
    }

    /** How a bulk settle went (all or nothing): how many claims settled (or went PENDING) and how many were refused. */
    public record BulkSettleView(int settled, int refused) {
    }

    /** Settle the selected claims together, in list order; a claim that cannot be settled is left as it is. */
    @ViewerCounts
    @PostMapping("/claims/bulk-settle")
    public BulkSettleView bulkSettle(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @RequestHeader(name = "X-User", defaultValue = "") String user,
            @RequestBody @Valid BulkRequest request) {
        ClaimService.BulkResult r = service.bulkSettle(sheetId, userOf(user), request.ids());
        return new BulkSettleView(r.done(), r.refused());
    }

    /** A settle as the claim's row submits it: the date it is settled as of (yyyy-MM-dd), null for the sheet's today. */
    public record SettleRequest(LocalDate on) {
    }

    /** Settle an OPEN claim; the user who opened or last edited it may not (403); a clerk above the clerk limit makes it PENDING.
     *  With a date, it is settled as of that date: its due frozen as it stood at the end of it (a date after
     *  today is refused, 400; a claim that did not exist then, 409). */
    @PostMapping("/claims/{id}/settle")
    public ClaimView settle(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader(name = "X-User", defaultValue = "") String user,
            @RequestBody(required = false) SettleRequest request) {
        if (request != null && request.on() != null) {
            return view(settleAsOf.settle(sheetId, userOf(user), id, request.on()));
        }
        return view(service.moveTo(sheetId, userOf(user), id, ClaimStatus.SETTLED));
    }

    /** Re-settle a SETTLED claim (a steward): its due is frozen again at today's figure. */
    @PostMapping("/claims/{id}/resettle")
    public ClaimView resettle(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader(name = "X-User", defaultValue = "") String user) {
        return view(service.resettle(sheetId, userOf(user), id));
    }

    /** A rejection as the claim's row submits it: the reason (required). */
    public record RejectRequest(@NotBlank @Size(max = 500) String reason) {
    }

    /** Approve a PENDING claim (a steward other than its opener or last editor): it becomes SETTLED, its due frozen now. */
    @PostMapping("/claims/{id}/approve")
    public ClaimView approve(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader(name = "X-User", defaultValue = "") String user) {
        return view(service.approve(sheetId, userOf(user), id));
    }

    /** Review a REVIEW claim (a steward): it is OPEN (numbered only when settled). */
    @PostMapping("/claims/{id}/review")
    public ClaimView review(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader(name = "X-User", defaultValue = "") String user) {
        return view(service.review(sheetId, userOf(user), id));
    }

    /** A review assignment as the claim's row submits it: the user to review it. */
    public record AssignReviewRequest(@Size(max = 100) String user) {
    }

    /** Assign a REVIEW claim to a user to review (a steward). */
    @PostMapping("/claims/{id}/review-assignee")
    public ClaimView assignReview(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader(name = "X-User", defaultValue = "") String user,
            @RequestBody @Valid AssignReviewRequest request) {
        return view(service.assignReview(sheetId, userOf(user), id, request.user() == null ? "" : request.user().trim()));
    }

    /** Reject a PENDING claim with a reason (a steward): it is OPEN again. */
    @PostMapping("/claims/{id}/reject")
    public ClaimView reject(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader(name = "X-User", defaultValue = "") String user,
            @RequestBody @Valid RejectRequest request) {
        return view(service.reject(sheetId, userOf(user), id, request.reason().trim()));
    }

    /** A reassignment as the claim's row submits it: the person the claim moves to. */
    public record ReassignRequest(@NotNull Long personId) {
    }

    /** Move a DRAFT, OPEN or PENDING claim to another person on the sheet (a steward). */
    @PostMapping("/claims/{id}/reassign")
    public ClaimView reassign(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader(name = "X-User", defaultValue = "") String user,
            @RequestBody @Valid ReassignRequest request) {
        return view(service.reassign(sheetId, userOf(user), id, request.personId()));
    }

    /** A proof as it is added: its kind, receipt or photo; null or blank when none is chosen (a receipt). */
    public record ProofRequest(@Size(max = 40) String kind) {
    }

    /** Raise a claim's proofs count by one; refused for a SETTLED or VOID claim, or one in a closed period. */
    @PostMapping("/claims/{id}/proof")
    public ClaimView addProof(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader(name = "X-User", defaultValue = "") String user,
            @RequestBody(required = false) @Valid ProofRequest request) {
        return view(service.addProof(sheetId, userOf(user), id, request == null ? null : request.kind()));
    }

    /** Add a line to a DRAFT claim; its amount becomes its lines' total. */
    @PostMapping("/claims/{id}/lines")
    public ClaimView addLine(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader(name = "X-User", defaultValue = "") String user,
            @RequestBody @Valid LineRequest request) {
        return view(service.addLine(sheetId, userOf(user), id, request.label(), request.qty(), request.unit()));
    }

    /** Comment a claim; an empty comment is refused (422). */
    @PostMapping("/claims/{id}/comments")
    public ClaimView comment(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader(name = "X-User", defaultValue = "") String user,
            @RequestBody @Valid CommentRequest request) {
        return view(service.comment(sheetId, userOf(user), id, request.text()));
    }

    /** Remind an OPEN or PENDING claim, once per sheet-today. */
    @PostMapping("/claims/{id}/remind")
    public ClaimView remind(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader(name = "X-User", defaultValue = "") String user) {
        return view(service.remind(sheetId, userOf(user), id));
    }

    /** A deferral as the claim's row submits it: the date the claim is deferred until. */
    public record DeferRequest(@NotNull LocalDate until) {
    }

    /** Defer an OPEN claim until a date after the sheet's today. */
    @PostMapping("/claims/{id}/defer")
    public ClaimView defer(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader(name = "X-User", defaultValue = "") String user,
            @RequestBody @Valid DeferRequest request) {
        return view(service.defer(sheetId, userOf(user), id, request.until()));
    }

    /** A re-dating as the claim's row submits it: the claim's new date. */
    public record RedateRequest(@NotNull LocalDate date) {
    }

    /** Re-date an OPEN or PENDING claim (a steward). */
    @PostMapping("/claims/{id}/redate")
    public ClaimView redate(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader(name = "X-User", defaultValue = "") String user,
            @RequestBody @Valid RedateRequest request) {
        return view(service.redate(sheetId, userOf(user), id, request.date()));
    }

    /** The due-by a steward sets on a claim directly. */
    public record DueByRequest(@NotNull LocalDate dueBy) {
    }

    /** Set the due-by of a DRAFT, OPEN or PENDING claim directly (a steward). */
    @PostMapping("/claims/{id}/due-by")
    public ClaimView setDueBy(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader(name = "X-User", defaultValue = "") String user,
            @RequestBody @Valid DueByRequest request) {
        return view(service.setDueBy(sheetId, userOf(user), id, request.dueBy()));
    }

    /** Hold an OPEN or PENDING claim, or release it when held. */
    @PostMapping("/claims/{id}/hold")
    public ClaimView hold(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader(name = "X-User", defaultValue = "") String user) {
        return view(service.toggleHold(sheetId, userOf(user), id));
    }

    /** Waive the late charge of an OPEN or PENDING claim (a steward). */
    @PostMapping("/claims/{id}/waive")
    public ClaimView waive(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader(name = "X-User", defaultValue = "") String user) {
        return view(service.waive(sheetId, userOf(user), id));
    }

    /** A split as the claim's row submits it: the amount to split off (two decimals at most). */
    public record SplitRequest(@NotNull @Digits(integer = 13, fraction = 2) BigDecimal amount) {
    }

    /** Split an amount off an OPEN claim into a new OPEN claim; the new claim is returned. */
    @PostMapping("/claims/{id}/split")
    public ClaimView split(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader(name = "X-User", defaultValue = "") String user,
            @RequestBody @Valid SplitRequest request) {
        return view(service.split(sheetId, userOf(user), id, request.amount()));
    }

    /** Part-settle an OPEN claim: split the amount off and settle the new claim at once; the new claim is returned. */
    @PostMapping("/claims/{id}/settle-part")
    public ClaimView settlePart(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader(name = "X-User", defaultValue = "") String user,
            @RequestBody @Valid SplitRequest request) {
        return view(service.partSettle(sheetId, userOf(user), id, request.amount()));
    }

    /** Delete a DRAFT claim: it becomes DELETED and counts nowhere. */
    @PostMapping("/claims/{id}/delete")
    public ClaimView delete(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader(name = "X-User", defaultValue = "") String user) {
        return view(service.delete(sheetId, userOf(user), id));
    }

    /** Restore a DELETED claim to DRAFT, on the same sheet-today it was deleted. */
    @PostMapping("/claims/{id}/restore")
    public ClaimView restore(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader(name = "X-User", defaultValue = "") String user) {
        return view(service.restore(sheetId, userOf(user), id));
    }

    /** A void as the claim's row submits it: the reason chosen from the sheet's list (none: null or blank). */
    public record VoidRequest(@Size(max = 1000) String reason) {
    }

    /** Void a DRAFT, OPEN or PENDING claim, or (a steward, within 7 days of its settlement) a SETTLED one;
     *  while the sheet's list of void reasons is not empty, with one of them. */
    @PostMapping("/claims/{id}/void")
    public ClaimView voidClaim(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader(name = "X-User", defaultValue = "") String user,
            @RequestBody(required = false) @Valid VoidRequest request) {
        return view(service.moveTo(sheetId, userOf(user), id, ClaimStatus.VOID,
                request == null ? null : request.reason()));
    }

    private static String userOf(String user) {
        return user.isBlank() ? "?" : user.trim();
    }

    /** A claim as the screen shows it, with its status log. */
    private ClaimView view(Claim claim) {
        return ClaimView.of(claim, service.logOf(claim), service.commentsOf(claim), service.linesOf(claim),
                service.sharesOf(claim));
    }
}
