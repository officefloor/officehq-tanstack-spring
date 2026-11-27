package net.officefloor.hq.app.claim;

import net.officefloor.hq.app.access.AccessService;
import net.officefloor.hq.app.template.ClaimTemplateService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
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

    /**
     * A claim's fields as the form sends them. The amount is a number with up to two decimals; a
     * negative one is a correction and must name, in {@code corrects}, the number of a settled claim of
     * the same person (sheet-wide, or within a period such as {@code P1-2} or {@code X-1}); a missing date takes the sheet's today; the note may be empty.
     */
    public record ClaimRequest(
            @NotNull @Pattern(regexp = "\\s*-?\\d{1,12}(\\.\\d{1,2})?\\s*") String amount,
            LocalDate date,
            @Size(max = 2000) String note,
            @Size(max = 255) @Pattern(regexp = "\\s*(0*[1-9]\\d*|\\S+-\\d+)?\\s*") String corrects,
            @NotBlank @Size(max = 200) String user,
            @Size(max = 255) String ref,
            @Size(max = 2000) String tags) {

        /** The external reference given, without surrounding spaces; null when blank (no reference). */
        String refValue() {
            return ClaimService.cleanRef(ref);
        }

        /** The number named, as claims carry it (a sheet-wide number without leading zeros); null when blank. */
        String correctsValue() {
            if (corrects == null || corrects.isBlank()) {
                return null;
            }
            String n = corrects.strip();
            return n.matches("\\d+") ? new java.math.BigInteger(n).toString() : n;
        }

        BigDecimal amountValue() {
            return new BigDecimal(amount.strip()).setScale(2);
        }
    }

    /** Who rejects a PENDING claim, and why. */
    public record RejectRequest(@NotBlank @Size(max = 500) String reason, @NotBlank @Size(max = 200) String user) {
    }

    /** Who moves a claim, and the person (by id) it moves to. */
    public record ReassignRequest(@NotNull Long personId, @NotBlank @Size(max = 200) String user) {
    }

    /** Who defers a claim, and the date it is deferred until. */
    public record DeferRequest(LocalDate until, @NotBlank @Size(max = 200) String user) {
    }

    /** Who re-dates a claim, and its new date. */
    public record RedateRequest(LocalDate date, @NotBlank @Size(max = 200) String user) {
    }

    /** Who splits a claim, and the amount (more than 0.00, less than the claim's) split off it. */
    public record SplitRequest(@NotNull @Pattern(regexp = "\\s*-?\\d{1,12}(\\.\\d{1,2})?\\s*") String amount,
            @NotBlank @Size(max = 200) String user) {

        BigDecimal amountValue() {
            return new BigDecimal(amount.strip()).setScale(2);
        }
    }

    /** Who asks for a claim's status change. */
    public record StatusRequest(@NotBlank @Size(max = 200) String user) {
    }

    /** Who assigns a REVIEW claim's review, and to whom (blank: refused). */
    public record AssignReviewRequest(@Size(max = 200) String assignee, @NotBlank @Size(max = 200) String user) {
    }

    /** Who adds a proof, and its kind: receipt or photo (blank or null: none chosen, a receipt). */
    public record ProofRequest(@NotBlank @Size(max = 200) String user,
            @jakarta.validation.constraints.Pattern(regexp = "\\s*(receipt|photo)?\\s*", message = "must be receipt or photo") String kind) {
        String kindValue() {
            return kind == null || kind.isBlank() ? null : kind.strip();
        }
    }

    /** Who settles a claim, and the date it is settled as of (null: the sheet's today, as it stands now). */
    public record SettleRequest(@NotBlank @Size(max = 200) String user, LocalDate on) {
    }

    /** Who voids a claim, and the reason from the sheet's list (null: none given). */
    public record VoidRequest(@NotBlank @Size(max = 200) String user, @Size(max = 200) String reason) {
    }

    /**
     * A claim as the screen shows it; the amount always carries two decimals. {@code settledDue} is the
     * due fixed when the claim was settled, or null when its due is live;
     * {@code openedBy} is the user who opened it, or null if never opened; {@code stated} whether its
     * person's last statement bound it, to {@code statedDue} (null: n/a); {@code corrects} the number a correction corrects, else null;
     * {@code proofs} how many proofs it carries;
     * {@code lockedBy} the user whose open editor locks it, else null;
     * {@code editedBy} the user who last edited it, else null;
     * {@code settleBatch} the number of the bulk settle that settled it, else null;
     * {@code roundsBy} the date that decides how its live figures round (against the sheet's policy
     * date): its own date, or for a correction the date of the claim it corrects.
     */
    public record ClaimView(long id, long personId, String amount, LocalDate date, String note, ClaimStatus status,
            String number, String settledDue, String openedBy, boolean stated, String statedDue, String corrects,
            LocalDate roundsBy, LocalDate dueBy, List<LogEntryView> log, LocalDate deferredUntil, boolean deferred,
            int proofs, int proofsReceipt, int proofsPhoto, String splitFrom, String lockedBy, boolean lateEntry, LocalDate remindedOn, String ref,
            String tags, String voidReason, List<CommentView> comments, String editedBy, Long settleBatch,
            List<LineView> lines, long addedSeq, LocalDate reviewOn, boolean waived, boolean held,
            List<ShareView> shares, String reviewAssigned, LocalDate pendingOn) {
        static ClaimView of(Claim c, LocalDate roundsBy, List<ClaimLog> log, LocalDate today,
                List<ClaimComment> comments, List<ClaimLine> lines, List<ClaimShare> shares) {
            return new ClaimView(c.getId(), c.getPersonId(), c.getAmount().setScale(2).toPlainString(),
                    c.getDate(), c.getNote(), c.getStatus(), c.getNumber(),
                    c.getSettledDue() == null ? null : c.getSettledDue().setScale(2).toPlainString(),
                    c.getOpenedBy(), c.isStated(),
                    c.getStatedDue() == null ? null : c.getStatedDue().setScale(2).toPlainString(),
                    c.getCorrects(), roundsBy, c.getDueBy(), log.stream().map(LogEntryView::of).toList(),
                    c.getDeferredUntil(), c.isDeferredOn(today), c.getProofs(), c.getProofsReceipt(), c.getProofsPhoto(), c.getSplitFrom(),
                    c.getLockedBy(), c.isLateEntry(), c.getRemindedOn(), c.getRef(),
                    c.getTags() == null ? "" : c.getTags().replace(",", ", "), c.getVoidReason(),
                    comments.stream().map(CommentView::of).toList(), c.getEditedBy(), c.getSettleBatch(),
                    lines.stream().map(LineView::of).toList(), c.getAddedSeq(),
                    c.getReviewOn(), c.isWaived(), c.isHeld(), shares.stream().map(ShareView::of).toList(),
                    c.getReviewAssigned(), c.getPendingOn());
        }
    }

    /** One line of a claim's status log: the status, who gave it, the sheet's today then, and the due then (null: n/a). */
    public record LogEntryView(ClaimStatus status, String by, LocalDate date, String due) {
        static LogEntryView of(ClaimLog l) {
            return new LogEntryView(l.getStatus(), l.getByUser(), l.getDate(),
                    l.getDue() == null ? null : l.getDue().setScale(2).toPlainString());
        }
    }

    /** One comment on a claim: who wrote it, the sheet's today then, and its text. */
    public record CommentView(String by, LocalDate date, String text) {
        static CommentView of(ClaimComment c) {
            return new CommentView(c.getByUser(), c.getDate(), c.getText());
        }
    }

    /** One share of a claim: the person holding it and their percent (two decimals). */
    public record ShareView(long personId, String share) {
        static ShareView of(ClaimShare s) {
            return new ShareView(s.getPersonId(), s.getShare().setScale(2).toPlainString());
        }
    }

    /** Who shares a claim, with whom (a person on the sheet) and the percent: two decimals, more than 0.00. */
    public record ShareRequest(@NotNull Long personId,
            @NotNull @Pattern(regexp = "\\s*\\d{1,3}(\\.\\d{1,2})?\\s*") String share,
            @NotBlank @Size(max = 200) String user) {

        BigDecimal shareValue() {
            return new BigDecimal(share.strip()).setScale(2);
        }
    }

    /** One line of a claim: its label, quantity and unit amount (two decimals). */
    public record LineView(String label, int qty, String unit) {
        static LineView of(ClaimLine l) {
            return new LineView(l.getLabel(), l.getQty(), l.getUnit().setScale(2).toPlainString());
        }
    }

    /**
     * Who adds a line to a claim, and the line: a label, a quantity (a whole number, at least 1) and a
     * unit amount with up to two decimals.
     */
    public record LineRequest(@NotBlank @Size(max = 200) String label,
            @NotNull @Pattern(regexp = "\\s*0*[1-9]\\d{0,5}\\s*") String qty,
            @NotNull @Pattern(regexp = "\\s*\\d{1,9}(\\.\\d{1,2})?\\s*") String unit,
            @NotBlank @Size(max = 200) String user) {

        int qtyValue() {
            return Integer.parseInt(qty.strip());
        }

        BigDecimal unitValue() {
            return new BigDecimal(unit.strip()).setScale(2);
        }
    }

    /** Who comments a claim, and the comment. */
    public record CommentRequest(@NotNull @Size(max = 2000) String text, @NotBlank @Size(max = 200) String user) {
    }

    /** The claims (by id) a bulk action applies to, and who asks for it. */
    public record BulkRequest(@NotNull @Size(max = 10000) List<@NotNull Long> ids,
            @NotBlank @Size(max = 200) String user) {
    }

    /** The claims (by id) a bulk move applies to, the person they go to, and who asks for it. */
    public record BulkReassignRequest(@NotNull @Size(max = 10000) List<@NotNull Long> ids,
            @NotNull Long personId, @NotBlank @Size(max = 200) String user) {
    }

    /** The claims (by id) a bulk re-date applies to, the new date, and who asks for it. */
    public record BulkRedateRequest(@NotNull @Size(max = 10000) List<@NotNull Long> ids, LocalDate date,
            @NotBlank @Size(max = 200) String user) {
    }

    /** The claims (by id) a bulk void applies to, the reason from the sheet's list (null: none), and who asks for it. */
    public record BulkVoidRequest(@NotNull @Size(max = 10000) List<@NotNull Long> ids, @Size(max = 200) String reason,
            @NotBlank @Size(max = 200) String user) {
    }

    /** How many claims a bulk void voided and how many it refused. */
    public record BulkVoidView(int voided, int refused) {
    }

    /** How many claims a bulk re-date re-dated and how many it refused. */
    public record BulkRedateView(int redated, int refused) {
    }

    /** How many claims a bulk move moved and how many it refused. */
    public record BulkReassignView(int reassigned, int refused) {
    }

    /** How many claims a bulk open opened and how many it refused. */
    public record BulkOpenView(int opened, int refused) {
    }

    /** How many claims a bulk settle settled (or sent to PENDING) and how many it refused. */
    public record BulkSettleView(int settled, int refused) {
    }

    /** Who adds a claim from a template, and the template's name. */
    public record FromTemplateRequest(@NotBlank @Size(max = 200) String template,
            @NotBlank @Size(max = 200) String user) {
    }

    private final ClaimService service;
    private final BulkClaimService bulk;
    private final ClaimTemplateService templates;
    private final AccessService access;

    private final ClaimAsOfService asOf;

    public ClaimController(ClaimService service, BulkClaimService bulk, ClaimTemplateService templates,
            AccessService access, ClaimAsOfService asOf) {
        this.asOf = asOf;
        this.service = service;
        this.access = access;
        this.bulk = bulk;
        this.templates = templates;
    }

    /** The sheet's claims, newest first. */
    @GetMapping("/claims")
    public List<ClaimView> list(@PathVariable String sheetId) {
        List<Claim> all = service.list(sheetId);
        java.util.Map<Long, List<ClaimLog>> logs = service.logs(sheetId);
        java.util.Map<Long, List<ClaimComment>> comments = service.comments(sheetId);
        java.util.Map<Long, List<ClaimLine>> lines = service.lines(sheetId);
        java.util.Map<Long, List<ClaimShare>> shares = service.shares(sheetId);
        LocalDate today = service.today(sheetId);
        return all.stream()
                .map(c -> ClaimView.of(c, ClaimService.roundingDate(c, all), logs.getOrDefault(c.getId(), List.of()),
                        today, comments.getOrDefault(c.getId(), List.of()),
                        lines.getOrDefault(c.getId(), List.of()), shares.getOrDefault(c.getId(), List.of())))
                .toList();
    }

    /** Every tag ever used on the sheet, by name. */
    @GetMapping("/tags")
    public List<String> tags(@PathVariable String sheetId) {
        return service.tags(sheetId);
    }

    private ClaimView view(String sheetId, Claim c) {
        return ClaimView.of(c, service.roundingDate(sheetId, c), service.log(sheetId, c.getId()), service.today(sheetId),
                service.comments(sheetId, c.getId()), service.lines(sheetId, c.getId()),
                service.shares(sheetId, c.getId()));
    }

    /** Add a claim to a person on the sheet. */
    @PostMapping("/people/{personId}/claims")
    @ResponseStatus(HttpStatus.CREATED)
    public ClaimView add(@PathVariable String sheetId, @PathVariable long personId,
            @Valid @RequestBody ClaimRequest request) {
        access.requireEditor(sheetId, request.user());
        return view(sheetId, service.add(sheetId, personId, request.amountValue(), request.date(), request.note(), request.correctsValue(), request.refValue(), request.tags(), request.user()));
    }

    /**
     * Add a DRAFT claim to a person with a template's amount and note as they are now, dated as a claim
     * given no date, under every rule of the claim form.
     */
    @PostMapping("/people/{personId}/claims/from-template")
    @ResponseStatus(HttpStatus.CREATED)
    public ClaimView addFromTemplate(@PathVariable String sheetId, @PathVariable long personId,
            @Valid @RequestBody FromTemplateRequest request) {
        access.requireEditor(sheetId, request.user());
        return view(sheetId, templates.addClaim(sheetId, personId, request.template(), request.user()));
    }

    /** Change a claim's amount, date and note. */
    @PutMapping("/claims/{id}")
    public ClaimView update(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody ClaimRequest request) {
        access.requireEditor(sheetId, request.user());
        return view(sheetId, service.update(sheetId, id, request.amountValue(), request.date(), request.note(), request.correctsValue(), request.refValue(), request.tags(), request.user()));
    }

    /** Open the claim's editor: locks it for every other user (refused if it cannot be edited or is locked). */
    @PostMapping("/claims/{id}/lock")
    public ClaimView lock(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody StatusRequest request) {
        access.requireEditor(sheetId, request.user());
        return view(sheetId, service.lock(sheetId, id, request.user()));
    }

    /** Cancel the claim's editor: releases the user's lock on it. */
    @PostMapping("/claims/{id}/unlock")
    public ClaimView unlock(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody StatusRequest request) {
        return view(sheetId, service.unlock(sheetId, id, request.user()));
    }

    /** Open a DRAFT claim. */
    @PostMapping("/claims/{id}/open")
    public ClaimView open(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody StatusRequest request) {
        access.requireEditor(sheetId, request.user());
        return view(sheetId, service.changeStatus(sheetId, id, ClaimStatus.OPEN, request.user()));
    }

    /** Open each of the selected claims that can be opened, in list order (unnumbered until settled); the rest are refused. */
    @PostMapping("/claims/bulk-open")
    public BulkOpenView bulkOpen(@PathVariable String sheetId, @Valid @RequestBody BulkRequest request) {
        BulkClaimService.Result r = bulk.open(sheetId, request.ids(), request.user());
        return new BulkOpenView(r.done(), r.refused());
    }

    /** Settle all the selected claims in list order, as a single settle would, or (any one refused) none of them. */
    @PostMapping("/claims/bulk-settle")
    public BulkSettleView bulkSettle(@PathVariable String sheetId, @Valid @RequestBody BulkRequest request) {
        BulkClaimService.Result r = bulk.settle(sheetId, request.ids(), request.user());
        return new BulkSettleView(r.done(), r.refused());
    }

    /** Re-date each of the selected claims in list order, as a single re-date would; the rest are refused. */
    @PostMapping("/claims/bulk-redate")
    public BulkRedateView bulkRedate(@PathVariable String sheetId, @Valid @RequestBody BulkRedateRequest request) {
        BulkClaimService.Result r = bulk.redate(sheetId, request.ids(), request.date(), request.user());
        return new BulkRedateView(r.done(), r.refused());
    }

    /** Void each of the selected claims in list order, as a single void would; the rest are refused. */
    @PostMapping("/claims/bulk-void")
    public BulkVoidView bulkVoid(@PathVariable String sheetId, @Valid @RequestBody BulkVoidRequest request) {
        String reason = request.reason() == null || request.reason().isBlank() ? null : request.reason();
        BulkClaimService.Result r = bulk.voidAll(sheetId, request.ids(), reason, request.user());
        return new BulkVoidView(r.done(), r.refused());
    }

    /** Move each of the selected claims to the person in list order, as a single move would; the rest are refused. */
    @PostMapping("/claims/bulk-reassign")
    public BulkReassignView bulkReassign(@PathVariable String sheetId, @Valid @RequestBody BulkReassignRequest request) {
        BulkClaimService.Result r = bulk.reassign(sheetId, request.ids(), request.personId(), request.user());
        return new BulkReassignView(r.done(), r.refused());
    }

    /**
     * Settle an OPEN claim; refused for the user who opened it. A clerk's settle of a claim whose due is
     * above the clerk limit sends it to PENDING instead.
     */
    @PostMapping("/claims/{id}/settle")
    public ClaimView settle(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody SettleRequest request) {
        access.requireEditor(sheetId, request.user());
        if (request.on() != null) {
            // Worked out first, outside the settle's own transaction, from the sheet as it stood then.
            ClaimAsOfService.DueOn due = asOf.dueOn(sheetId, id, request.on());
            return view(sheetId, service.settleAsOf(sheetId, id, request.user(), due));
        }
        return view(sheetId, service.changeStatus(sheetId, id, ClaimStatus.SETTLED, request.user()));
    }

    /** A steward reviews a REVIEW claim: it becomes OPEN, still unnumbered until it is settled. */
    @PostMapping("/claims/{id}/review")
    public ClaimView review(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody StatusRequest request) {
        access.requireEditor(sheetId, request.user());
        return view(sheetId, service.review(sheetId, id, request.user()));
    }

    /** A steward approves a PENDING claim (not one they opened): it becomes SETTLED. */
    @PostMapping("/claims/{id}/approve")
    public ClaimView approve(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody StatusRequest request) {
        access.requireEditor(sheetId, request.user());
        return view(sheetId, service.approve(sheetId, id, request.user()));
    }

    /** A steward re-settles a SETTLED claim at the figure it would have today as an open, unbound claim. */
    @PostMapping("/claims/{id}/resettle")
    public ClaimView resettle(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody StatusRequest request) {
        access.requireEditor(sheetId, request.user());
        return view(sheetId, service.resettle(sheetId, id, request.user()));
    }

    /** A steward rejects a PENDING claim, with a reason: it goes back to OPEN. */
    @PostMapping("/claims/{id}/reject")
    public ClaimView reject(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody RejectRequest request) {
        access.requireEditor(sheetId, request.user());
        return view(sheetId, service.reject(sheetId, id, request.reason(), request.user()));
    }

    /** A steward moves a DRAFT, OPEN or PENDING claim to another person on the sheet. */
    @PostMapping("/claims/{id}/reassign")
    public ClaimView reassign(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody ReassignRequest request) {
        access.requireEditor(sheetId, request.user());
        return view(sheetId, service.reassign(sheetId, id, request.personId(), request.user()));
    }

    /** Defer an OPEN claim until a date after the sheet's today. */
    @PostMapping("/claims/{id}/defer")
    public ClaimView defer(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody DeferRequest request) {
        access.requireEditor(sheetId, request.user());
        return view(sheetId, service.defer(sheetId, id, request.until(), request.user()));
    }

    /** A steward waives an OPEN or PENDING claim's late charge. */
    @PostMapping("/claims/{id}/waive")
    public ClaimView waive(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody StatusRequest request) {
        access.requireEditor(sheetId, request.user());
        return view(sheetId, service.waive(sheetId, id, request.user()));
    }

    /** A steward assigns a REVIEW claim's review to a user. */
    @PostMapping("/claims/{id}/assign-review")
    public ClaimView assignReview(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody AssignReviewRequest request) {
        access.requireEditor(sheetId, request.user());
        return view(sheetId, service.assignReview(sheetId, id, request.assignee(), request.user()));
    }

    /** Hold an OPEN or PENDING claim, or release it when held. */
    @PostMapping("/claims/{id}/hold")
    public ClaimView hold(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody StatusRequest request) {
        access.requireEditor(sheetId, request.user());
        return view(sheetId, service.toggleHold(sheetId, id, request.user()));
    }

    /**
     * Split an amount off an OPEN claim: a new OPEN claim with that amount, the same date and note, is
     * listed under the person; the original keeps the rest. Answers the new claim.
     */
    @PostMapping("/claims/{id}/split")
    @ResponseStatus(HttpStatus.CREATED)
    public ClaimView split(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody SplitRequest request) {
        access.requireEditor(sheetId, request.user());
        return view(sheetId, service.split(sheetId, id, request.amountValue(), request.user()));
    }

    /**
     * Part-settle an OPEN claim: the amount is split off it and the new claim settled at once (PENDING
     * above the clerk limit). Answers the new claim.
     */
    @PostMapping("/claims/{id}/settle-part")
    @ResponseStatus(HttpStatus.CREATED)
    public ClaimView settlePart(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody SplitRequest request) {
        access.requireEditor(sheetId, request.user());
        return view(sheetId, service.settlePart(sheetId, id, request.amountValue(), request.user()));
    }

    /** A steward re-dates an OPEN or PENDING claim. */
    @PostMapping("/claims/{id}/redate")
    public ClaimView redate(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody RedateRequest request) {
        access.requireEditor(sheetId, request.user());
        return view(sheetId, service.redate(sheetId, id, request.date(), request.user()));
    }

    /** A steward sets a DRAFT, OPEN or PENDING claim's due-by directly. */
    @PostMapping("/claims/{id}/due-by")
    public ClaimView setDueBy(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody RedateRequest request) {
        access.requireEditor(sheetId, request.user());
        return view(sheetId, service.setDueBy(sheetId, id, request.date(), request.user()));
    }

    /** Remind an OPEN or PENDING claim, once per sheet-today. */
    @PostMapping("/claims/{id}/remind")
    public ClaimView remind(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody StatusRequest request) {
        access.requireEditor(sheetId, request.user());
        return view(sheetId, service.remind(sheetId, id, request.user()));
    }

    /** Delete a DRAFT claim: it becomes DELETED and counts nowhere. */
    @PostMapping("/claims/{id}/delete")
    public ClaimView delete(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody StatusRequest request) {
        access.requireEditor(sheetId, request.user());
        return view(sheetId, service.delete(sheetId, id, request.user()));
    }

    /** Restore a DELETED claim to DRAFT, on the same sheet-today it was deleted. */
    @PostMapping("/claims/{id}/restore")
    public ClaimView restore(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody StatusRequest request) {
        access.requireEditor(sheetId, request.user());
        return view(sheetId, service.restore(sheetId, id, request.user()));
    }

    /** Raise a claim's proofs count by one (not on a SETTLED or VOID claim). */
    @PostMapping("/claims/{id}/proof")
    public ClaimView addProof(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody ProofRequest request) {
        access.requireEditor(sheetId, request.user());
        return view(sheetId, service.addProof(sheetId, id, request.kindValue(), request.user()));
    }

    /** Void a DRAFT, OPEN or PENDING claim, or (a steward, within 7 days of its settlement) a SETTLED one. */
    @PostMapping("/claims/{id}/void")
    public ClaimView voidClaim(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody VoidRequest request) {
        access.requireEditor(sheetId, request.user());
        return view(sheetId, service.changeStatus(sheetId, id, ClaimStatus.VOID, request.user(), request.reason()));
    }

    /**
     * Share a claim with another person on the sheet: a percent of its due. Refused for the claim's own
     * person, a person already holding a share, shares totalling more than 100.00, and a SETTLED, VOID or
     * DELETED claim.
     */
    @PostMapping("/claims/{id}/shares")
    @ResponseStatus(HttpStatus.CREATED)
    public ClaimView share(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody ShareRequest request) {
        access.requireEditor(sheetId, request.user());
        return view(sheetId, service.share(sheetId, id, request.personId(), request.shareValue(), request.user()));
    }

    /** Comment a claim; an empty comment is refused. */
    @PostMapping("/claims/{id}/comments")
    @ResponseStatus(HttpStatus.CREATED)
    public ClaimView comment(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody CommentRequest request) {
        access.requireEditor(sheetId, request.user());
        return view(sheetId, service.comment(sheetId, id, request.text(), request.user()));
    }

    /**
     * Add a line to a DRAFT claim: its amount becomes its lines' total. Counts as editing the claim:
     * refused for a claim that is not a DRAFT, in a closed period or locked by another user's editor.
     */
    @PostMapping("/claims/{id}/lines")
    @ResponseStatus(HttpStatus.CREATED)
    public ClaimView addLine(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody LineRequest request) {
        access.requireEditor(sheetId, request.user());
        return view(sheetId, service.addLine(sheetId, id, request.label(), request.qtyValue(), request.unitValue(),
                request.user()));
    }
}
