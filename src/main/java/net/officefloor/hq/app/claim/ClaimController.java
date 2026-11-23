package net.officefloor.hq.app.claim;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.template.ClaimTemplate;
import net.officefloor.hq.app.template.ClaimTemplateService;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheet}")
@Validated
public class ClaimController {

    /** A claim as entered: an amount with up to two decimals (negative only for a correction, which
     *  names the number of the settled claim it corrects); a null date is today. */
    public record ClaimRequest(@NotBlank @Size(max = 100) String user,
            @NotNull @Digits(integer = 12, fraction = 2) BigDecimal amount,
            LocalDate date, @Size(max = 1000) String note, @Size(max = 120) @Pattern(regexp = "[^\\s]+") String corrects,
            @Size(max = 120) @Pattern(regexp = "[^\\r\\n]*") String ref,
            @Size(max = 1000) @Pattern(regexp = "[^\\r\\n]*") String tags) {
    }

    /** Who adds a claim from a template, and the template's name. */
    public record FromTemplateRequest(@NotBlank @Size(max = 100) String user, @NotBlank @Size(max = 100) String template) {
    }

    /** Who changes a claim's status. */
    public record StatusRequest(@NotBlank @Size(max = 100) String user) {
    }

    /** Who settles a claim, and the date it is settled as of (null for the sheet's today, as it stands now). */
    public record SettleRequest(@NotBlank @Size(max = 100) String user, LocalDate on) {
    }

    /** Who voids a claim, and the reason chosen from the sheet's list (blank or null for none). */
    public record VoidRequest(@NotBlank @Size(max = 100) String user, @Size(max = 100) String reason) {
    }

    /** Who rejects a pending claim, and why. */
    public record RejectRequest(@NotBlank @Size(max = 100) String user,
            @NotBlank @Size(max = 200) @Pattern(regexp = "[^\\r\\n]+") String reason) {
    }

    /** Who defers a claim, and the date it is deferred until. */
    public record DeferRequest(@NotBlank @Size(max = 100) String user, @NotNull LocalDate until) {
    }

    /** Who comments on a claim, and the comment (one line). */
    public record CommentRequest(@NotBlank @Size(max = 100) String user,
            @Size(max = 1000) @Pattern(regexp = "[^\\r\\n]*") String text) {
    }

    /** A comment on a claim: who wrote it, the sheet's today then, and its text. */
    public record CommentView(String by, LocalDate on, String text) {
        static CommentView of(ClaimComment c) {
            return new CommentView(c.getBy(), c.getOn(), c.getText());
        }
    }

    /** Who adds a line to a claim: a label, a whole quantity (at least 1) and a unit amount (two decimals). */
    public record LineRequest(@NotBlank @Size(max = 100) String user,
            @NotBlank @Size(max = 200) @Pattern(regexp = "[^\\r\\n]*") String label,
            @NotNull @Min(1) Integer qty,
            @NotNull @PositiveOrZero @Digits(integer = 12, fraction = 2) BigDecimal unit) {
    }

    /** A line of a claim: its label, quantity and unit amount (two decimals). */
    public record LineView(String label, int qty, String unit) {
        static LineView of(ClaimLine l) {
            return new LineView(l.getLabel(), l.getQty(), money(l.getUnit()));
        }
    }

    /** Who splits a claim, and the amount split off it. */
    public record SplitRequest(@NotBlank @Size(max = 100) String user,
            @NotNull @Digits(integer = 12, fraction = 2) BigDecimal amount) {
    }

    /** Who re-dates a claim, and its new date. */
    public record RedateRequest(@NotBlank @Size(max = 100) String user, @NotNull LocalDate date) {
    }

    /** Who sets a claim's due-by, and the due-by. */
    public record SetDueByRequest(@NotBlank @Size(max = 100) String user, @NotNull LocalDate dueBy) {
    }

    /** Who assigns a claim's review, and the user it is assigned to. */
    public record AssignReviewRequest(@NotBlank @Size(max = 100) String user,
            @NotBlank @Size(max = 100) String assignee) {
    }

    /** Who moves a claim, and the person it moves to. */
    public record ReassignRequest(@NotBlank @Size(max = 100) String user, @NotNull Long toPersonId) {
    }

    /** One line of a claim's status log: the status, who gave it, the sheet's today then and the due
     *  computed at that moment (two decimals, or "n/a" when unknown). */
    public record LogLineView(ClaimStatus status, String by, LocalDate on, String due) {
        static LogLineView of(ClaimLogEntry e) {
            return new LogLineView(e.getStatus(), e.getBy(), e.getOn(),
                    e.getDue() == null ? "n/a" : money(e.getDue()));
        }
    }

    /** A claim with its status log (oldest first); the amount is shown with two decimals. */
    public record ClaimView(Long id, Long personId, String amount, LocalDate date, String note, ClaimStatus status,
            String number, String openedBy, boolean stated, String corrects, List<LogLineView> log,
            boolean deferred, LocalDate deferredUntil, int proofs, int proofsReceipt, int proofsPhoto, String splitFrom, String lockedBy,
            boolean lateEntry, LocalDate dueBy, LocalDate remindedOn, String ref, List<String> tags,
            String voidReason, List<CommentView> comments, Integer batch, List<LineView> lines,
            boolean reviewLate, boolean waived, boolean held, List<ShareView> shares, String reviewAssignee,
            boolean pendingLate, int policy) {
        static ClaimView of(Claim c, List<ClaimLogEntry> log, List<ClaimComment> comments, List<ClaimLine> lines,
                LocalDate today, Integer reviewSla, Integer pendingSla, List<ClaimShareService.Holder> holders,
                net.officefloor.hq.app.sheet.PolicyVersions policies) {
            return new ClaimView(c.getId(), c.getPersonId(), money(c.getAmount()), c.getDate(), c.getNote(),
                    c.getStatus(), c.getNumber(), c.getOpenedBy(), c.isStated(),
                    c.getCorrects(), log.stream().map(LogLineView::of).toList(),
                    // shown while the deferred-until date is ahead, whatever the claim's status since,
                    // unless a statement binds it (the deferral waits for the binding to end)
                    !c.isStated() && c.getDeferredUntil() != null && today.isBefore(c.getDeferredUntil()),
                    c.getDeferredUntil(), c.getProofs(), c.getProofs(ProofKind.RECEIPT), c.getProofs(ProofKind.PHOTO), c.getSplitFrom(), c.lockHolder(today),
                    c.isLateEntry(), c.getDueBy(), c.getRemindedOn(), c.getRef(), c.getTags(),
                    c.getVoidReason(), comments.stream().map(CommentView::of).toList(),
                    c.getSettleBatch(), lines.stream().map(LineView::of).toList(),
                    c.isReviewLate(reviewSla, today), c.isWaived(), c.isHeld(),
                    holders.stream().map(ShareView::of).toList(), c.getReviewAssignee(),
                    c.isPendingLate(pendingSla, today), policies.on(c.getDate()));
        }
    }

    /** Who shares a claim with another person, and that person's share (two decimals, above 0.00). */
    public record ShareRequest(@NotBlank @Size(max = 100) String user, @NotNull Long personId,
            @NotNull @Digits(integer = 3, fraction = 2) BigDecimal share) {
    }

    /** A holder of a share of a claim: their id, name and share (two decimals). */
    public record ShareView(Long personId, String name, String share) {
        static ShareView of(ClaimShareService.Holder h) {
            return new ShareView(h.personId(), h.name(), money(h.share()));
        }
    }

    /** Each person's claimed (by person id) and the sheet's claimed-total, with two decimals. */
    public record SummaryView(Map<Long, String> claimed, String total) {
    }

    private final ClaimService service;
    private final RollupService rollup;
    private final PartSettleService partSettle;
    private final SettleAsOfService settleAsOf;
    private final ClaimTemplateService templates;
    private final ClaimShareService shares;

    public ClaimController(ClaimService service, RollupService rollup, ClaimTemplateService templates,
            PartSettleService partSettle, SettleAsOfService settleAsOf, ClaimShareService shares) {
        this.shares = shares;
        this.partSettle = partSettle;
        this.settleAsOf = settleAsOf;
        this.service = service;
        this.rollup = rollup;
        this.templates = templates;
    }

    /**
     * One policy version as the viewer shows it: its number (from 1, in the order made), its
     * from-date (null: from the start), the setting it changed with its value (blank for none) and
     * how many of the sheet's claims fall under it (their date's version in force).
     */
    public record PolicyVersionView(int version, LocalDate from, String key, String value, int claims) {
    }

    /** The sheet's policy versions, oldest first, each with the count of claims whose version it is. */
    @GetMapping("/policy-versions")
    public List<PolicyVersionView> policyVersions(@PathVariable @NotBlank @Size(max = 100) String sheet) {
        net.officefloor.hq.app.sheet.PolicyVersions policies = service.policyVersions(sheet);
        int[] counts = new int[policies.current() + 1];
        for (Claim c : service.list(sheet)) {
            counts[policies.on(c.getDate())]++;
        }
        List<net.officefloor.hq.app.sheet.PolicyVersions.Version> versions = policies.versions();
        List<PolicyVersionView> out = new java.util.ArrayList<>();
        for (int i = 0; i < versions.size(); i++) {
            var v = versions.get(i);
            out.add(new PolicyVersionView(i + 1, v.from(), v.key(), v.value() == null ? "" : v.value(), counts[i + 1]));
        }
        return out;
    }

    /** The sheet's claims, newest first. */
    @GetMapping("/claims")
    public List<ClaimView> list(@PathVariable @NotBlank @Size(max = 100) String sheet) {
        Map<Long, List<ClaimLogEntry>> logs = service.logs(sheet);
        Map<Long, List<ClaimComment>> comments = service.comments(sheet);
        Map<Long, List<ClaimLine>> lines = service.lines(sheet);
        LocalDate today = service.today(sheet);
        Integer reviewSla = service.reviewSla(sheet);
        Integer pendingSla = service.pendingSla(sheet);
        Map<Long, List<ClaimShareService.Holder>> holders = shares.holders(sheet);
        net.officefloor.hq.app.sheet.PolicyVersions policies = service.policyVersions(sheet);
        return service.list(sheet).stream().map(c -> ClaimView.of(c, logs.getOrDefault(c.getId(), List.of()),
                comments.getOrDefault(c.getId(), List.of()), lines.getOrDefault(c.getId(), List.of()), today,
                reviewSla, pendingSla, holders.getOrDefault(c.getId(), List.of()), policies))
                .toList();
    }

    /** Each person's claimed and the sheet's claimed-total. */
    @GetMapping("/claims/summary")
    public SummaryView summary(@PathVariable @NotBlank @Size(max = 100) String sheet) {
        ClaimService.Summary s = service.summary(sheet);
        return new SummaryView(
                s.claimed().entrySet().stream().collect(Collectors.toMap(Map.Entry::getKey, e -> money(e.getValue()))),
                money(s.total()));
    }

    /** Adds a claim to the person. */
    @PostMapping("/people/{personId}/claims")
    @ResponseStatus(HttpStatus.CREATED)
    public ClaimView add(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long personId,
            @RequestBody @Valid ClaimRequest request) {
        return view(rollup.change(sheet, request.user(),
                () -> service.add(sheet, request.user(), personId, request.amount(), request.date(), request.note(),
                        request.corrects(), request.ref(), request.tags())));
    }

    /** Adds a DRAFT claim to the person with the template's amount and note as they stand now, dated
     *  as a claim given no date, by every rule of the claim form. */
    @PostMapping("/people/{personId}/claims/from-template")
    @ResponseStatus(HttpStatus.CREATED)
    public ClaimView addFromTemplate(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long personId,
            @RequestBody @Valid FromTemplateRequest request) {
        ClaimTemplate t = templates.require(sheet, request.template());
        return view(rollup.change(sheet, request.user(),
                () -> service.add(sheet, request.user(), personId, t.getAmount(), null, t.getNote(), null, null, null)));
    }

    /** Edits a claim. */
    @PutMapping("/people/{personId}/claims/{id}")
    public ClaimView update(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long personId,
            @PathVariable Long id, @RequestBody @Valid ClaimRequest request) {
        return view(rollup.change(sheet, request.user(),
                () -> service.update(sheet, request.user(), personId, id, request.amount(), request.date(), request.note(),
                        request.corrects(), request.ref(), request.tags())));
    }

    /** Opens the claim's editor: locks it for the user against everyone else. */
    @PostMapping("/people/{personId}/claims/{id}/lock")
    public ClaimView lock(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long personId,
            @PathVariable Long id, @RequestBody @Valid StatusRequest request) {
        return view(service.lock(sheet, request.user(), personId, id));
    }

    /** Closes the claim's editor without saving: releases the user's lock on it. */
    @PostMapping("/people/{personId}/claims/{id}/unlock")
    public ClaimView unlock(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long personId,
            @PathVariable Long id, @RequestBody @Valid StatusRequest request) {
        return view(service.unlock(sheet, request.user(), personId, id));
    }

    /** Opens a DRAFT claim. */
    @PostMapping("/people/{personId}/claims/{id}/open")
    public ClaimView open(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long personId,
            @PathVariable Long id, @RequestBody @Valid StatusRequest request) {
        return view(rollup.change(sheet, request.user(),
                () -> service.changeStatus(sheet, request.user(), personId, id, ClaimStatus.OPEN)));
    }

    /**
     * Settles an OPEN claim (a clerk's above the clerk limit goes PENDING instead). Given a date on or
     * before the sheet's today, the frozen figure is the claim's due as the as-of view shows it at
     * the end of that date.
     */
    @PostMapping("/people/{personId}/claims/{id}/settle")
    public ClaimView settle(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long personId,
            @PathVariable Long id, @RequestBody @Valid SettleRequest request) {
        if (request.on() == null) {
            return view(rollup.change(sheet, request.user(),
                    () -> service.changeStatus(sheet, request.user(), personId, id, ClaimStatus.SETTLED)));
        }
        SettleAsOfService.Figure figure = settleAsOf.dueAsOf(sheet, personId, id, request.on());
        return view(rollup.change(sheet, request.user(),
                () -> service.settleAsOf(sheet, request.user(), personId, id, request.on(), figure.due())));
    }

    /** Shares a claim (not SETTLED, VOID or DELETED) with another person on the sheet. */
    @PostMapping("/people/{personId}/claims/{id}/share")
    public ClaimView share(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long personId,
            @PathVariable Long id, @RequestBody @Valid ShareRequest request) {
        return view(rollup.change(sheet, request.user(),
                () -> shares.share(sheet, request.user(), personId, id, request.personId(), request.share())));
    }

    /** Defers an OPEN claim until a date after the sheet's today. */
    @PostMapping("/people/{personId}/claims/{id}/defer")
    public ClaimView defer(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long personId,
            @PathVariable Long id, @RequestBody @Valid DeferRequest request) {
        return view(rollup.change(sheet, request.user(),
                () -> service.defer(sheet, request.user(), personId, id, request.until())));
    }

    /** A proof as added: its kind, receipt or photo (blank or missing: none chosen, a receipt). */
    public record ProofRequest(@NotBlank @Size(max = 100) String user,
            @Pattern(regexp = "|receipt|photo") String kind) {
    }

    /** Raises a claim's proofs count, and its count of the proof's kind, by one. */
    @PostMapping("/people/{personId}/claims/{id}/proof")
    public ClaimView addProof(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long personId,
            @PathVariable Long id, @RequestBody @Valid ProofRequest request) {
        String kind = request.kind() == null ? "" : request.kind();
        return view(service.addProof(sheet, request.user(), personId, id, kind.isEmpty() ? null : ProofKind.of(kind)));
    }

    /** Reminds an OPEN or PENDING claim, once per sheet-today. */
    @PostMapping("/people/{personId}/claims/{id}/remind")
    public ClaimView remind(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long personId,
            @PathVariable Long id, @RequestBody @Valid StatusRequest request) {
        return view(service.remind(sheet, request.user(), personId, id));
    }

    /** Approves a PENDING claim: it is settled at its live due. */
    @PostMapping("/people/{personId}/claims/{id}/approve")
    public ClaimView approve(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long personId,
            @PathVariable Long id, @RequestBody @Valid StatusRequest request) {
        return view(rollup.change(sheet, request.user(),
                () -> service.approve(sheet, request.user(), personId, id)));
    }

    /** Reviews a REVIEW claim (a steward only): it is OPEN, with its number. */
    @PostMapping("/people/{personId}/claims/{id}/review")
    public ClaimView review(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long personId,
            @PathVariable Long id, @RequestBody @Valid StatusRequest request) {
        return view(rollup.change(sheet, request.user(),
                () -> service.review(sheet, request.user(), personId, id)));
    }

    /** Adds a comment to a claim, kept with the user and the sheet's today. */
    @PostMapping("/people/{personId}/claims/{id}/comments")
    @ResponseStatus(HttpStatus.CREATED)
    public ClaimView comment(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long personId,
            @PathVariable Long id, @RequestBody @Valid CommentRequest request) {
        return view(service.addComment(sheet, request.user(), personId, id, request.text()));
    }

    /** Adds a line to a DRAFT claim: its amount becomes its lines added up. */
    @PostMapping("/people/{personId}/claims/{id}/lines")
    @ResponseStatus(HttpStatus.CREATED)
    public ClaimView addLine(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long personId,
            @PathVariable Long id, @RequestBody @Valid LineRequest request) {
        return view(rollup.change(sheet, request.user(),
                () -> service.addLine(sheet, request.user(), personId, id, request.label(), request.qty(),
                        request.unit())));
    }

    /** Re-settles a SETTLED claim at its figure today (a steward only). */
    @PostMapping("/people/{personId}/claims/{id}/resettle")
    public ClaimView resettle(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long personId,
            @PathVariable Long id, @RequestBody @Valid StatusRequest request) {
        return view(rollup.change(sheet, request.user(),
                () -> service.resettle(sheet, request.user(), personId, id)));
    }

    /** Rejects a PENDING claim with a reason: it is OPEN again. */
    @PostMapping("/people/{personId}/claims/{id}/reject")
    public ClaimView reject(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long personId,
            @PathVariable Long id, @RequestBody @Valid RejectRequest request) {
        return view(rollup.change(sheet, request.user(),
                () -> service.reject(sheet, request.user(), personId, id, request.reason())));
    }

    /** Voids a DRAFT, OPEN or PENDING claim, or (by a steward, within a week of its settlement) a SETTLED one. */
    @PostMapping("/people/{personId}/claims/{id}/void")
    public ClaimView voidClaim(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long personId,
            @PathVariable Long id, @RequestBody @Valid VoidRequest request) {
        return view(rollup.change(sheet, request.user(),
                () -> service.changeStatus(sheet, request.user(), personId, id, ClaimStatus.VOID, request.reason())));
    }

    /** Deletes a DRAFT claim: it is DELETED and counts nowhere. */
    @PostMapping("/people/{personId}/claims/{id}/delete")
    public ClaimView delete(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long personId,
            @PathVariable Long id, @RequestBody @Valid StatusRequest request) {
        return view(rollup.change(sheet, request.user(),
                () -> service.delete(sheet, request.user(), personId, id)));
    }

    /** Restores a DELETED claim to DRAFT, on the sheet-today it was deleted only. */
    @PostMapping("/people/{personId}/claims/{id}/restore")
    public ClaimView restore(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long personId,
            @PathVariable Long id, @RequestBody @Valid StatusRequest request) {
        return view(rollup.change(sheet, request.user(),
                () -> service.restore(sheet, request.user(), personId, id)));
    }

    /** Splits an amount off an OPEN claim into a new OPEN claim of the same person. */
    @PostMapping("/people/{personId}/claims/{id}/split")
    @ResponseStatus(HttpStatus.CREATED)
    public ClaimView split(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long personId,
            @PathVariable Long id, @RequestBody @Valid SplitRequest request) {
        return view(rollup.change(sheet, request.user(),
                () -> service.split(sheet, request.user(), personId, id, request.amount())));
    }

    /** Part-settles an OPEN claim: splits the amount off it and settles the new claim at once. */
    @PostMapping("/people/{personId}/claims/{id}/settle-part")
    @ResponseStatus(HttpStatus.CREATED)
    public ClaimView settlePart(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long personId,
            @PathVariable Long id, @RequestBody @Valid SplitRequest request) {
        return view(partSettle.settlePart(sheet, request.user(), personId, id, request.amount()));
    }

    /** Re-dates an OPEN or PENDING claim (a steward only). */
    @PostMapping("/people/{personId}/claims/{id}/redate")
    public ClaimView redate(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long personId,
            @PathVariable Long id, @RequestBody @Valid RedateRequest request) {
        return view(rollup.change(sheet, request.user(),
                () -> service.redate(sheet, request.user(), personId, id, request.date())));
    }

    /** Sets the due-by of a DRAFT, OPEN or PENDING claim directly (a steward only). */
    @PostMapping("/people/{personId}/claims/{id}/due-by")
    public ClaimView setDueBy(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long personId,
            @PathVariable Long id, @RequestBody @Valid SetDueByRequest request) {
        return view(rollup.change(sheet, request.user(),
                () -> service.setDueBy(sheet, request.user(), personId, id, request.dueBy())));
    }

    /** Waives the late charge of an OPEN or PENDING claim (a steward only). */
    @PostMapping("/people/{personId}/claims/{id}/waive")
    public ClaimView waive(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long personId,
            @PathVariable Long id, @RequestBody @Valid StatusRequest request) {
        return view(rollup.change(sheet, request.user(),
                () -> service.waive(sheet, request.user(), personId, id)));
    }

    /** Assigns a REVIEW claim's review to a user (a steward only). */
    @PostMapping("/people/{personId}/claims/{id}/assign-review")
    public ClaimView assignReview(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long personId,
            @PathVariable Long id, @RequestBody @Valid AssignReviewRequest request) {
        return view(service.assignReview(sheet, request.user(), personId, id, request.assignee()));
    }

    /** Holds an OPEN or PENDING claim, or releases it when held. */
    @PostMapping("/people/{personId}/claims/{id}/hold")
    public ClaimView hold(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long personId,
            @PathVariable Long id, @RequestBody @Valid StatusRequest request) {
        return view(rollup.change(sheet, request.user(),
                () -> service.toggleHold(sheet, request.user(), personId, id)));
    }

    /** Moves a DRAFT, OPEN or PENDING claim to another person on the sheet (a steward only). */
    @PostMapping("/people/{personId}/claims/{id}/reassign")
    public ClaimView reassign(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long personId,
            @PathVariable Long id, @RequestBody @Valid ReassignRequest request) {
        return view(rollup.change(sheet, request.user(),
                () -> service.reassign(sheet, request.user(), personId, id, request.toPersonId())));
    }

    private ClaimView view(Claim c) {
        return ClaimView.of(c, service.log(c.getId()), service.comments(c.getId()), service.lines(c.getId()),
                service.today(c.getSheetId()), service.reviewSla(c.getSheetId()),
                service.pendingSla(c.getSheetId()),
                shares.holders(c.getSheetId()).getOrDefault(c.getId(), List.of()),
                service.policyVersions(c.getSheetId()));
    }

    private static String money(BigDecimal amount) {
        return amount.setScale(2).toPlainString();
    }
}
