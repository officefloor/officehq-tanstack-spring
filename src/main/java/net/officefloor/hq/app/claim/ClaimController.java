package net.officefloor.hq.app.claim;

import net.officefloor.hq.app.role.RoleService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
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

/** The claims on a sheet: list them (newest first), add one to a person, edit one, open, settle or void one, approve or reject a pending one. */
@RestController
@RequestMapping("/api/sheets/{sheetId}")
public class ClaimController {

    /**
     * A claim's fields as the form submits them. The amount is required, with at most two decimals
     * (otherwise 400); a missing date takes the sheet's today; the note may be empty. A negative
     * amount is a correction and must name in {@code corrects} the number of a SETTLED claim of the
     * same person (otherwise 422).
     */
    public record ClaimForm(
            @NotNull @Digits(integer = 12, fraction = 2) BigDecimal amount,
            LocalDate date,
            @Size(max = 500) String note,
            @Size(max = 120) String corrects,
            @Size(max = 120) String ref,
            @Size(max = 1000) String tags,
            @NotBlank @Size(max = 100) String user) {}

    /** Who is changing a claim's status. */
    public record StatusForm(@NotBlank @Size(max = 100) String user) {}

    /** Who settles a claim, and the date it is settled as of (none: the sheet's today, its due now). */
    public record SettleForm(@NotBlank @Size(max = 100) String user, LocalDate on) {}

    /** Who adds a proof, and its kind: receipt or photo (none: receipt, and not recorded). */
    public record ProofForm(@NotBlank @Size(max = 100) String user,
                            @jakarta.validation.constraints.Pattern(regexp = "receipt|photo") String kind) {}

    /** Who voids a claim, and the reason from the sheet's list (none: blank). */
    public record VoidForm(@NotBlank @Size(max = 100) String user, @Size(max = 200) String reason) {}

    /** Who defers a claim, and the date (after the sheet's today) it is deferred until. */
    public record DeferForm(@NotBlank @Size(max = 100) String user, @NotNull LocalDate until) {}

    /** A steward re-dating a claim, and its new date. */
    public record DueByForm(@NotBlank @Size(max = 100) String user, @NotNull LocalDate dueBy) {}

    public record RedateForm(@NotBlank @Size(max = 100) String user, @NotNull LocalDate date) {}

    /** A steward rejecting a PENDING claim, and why (required). */
    public record RejectForm(@NotBlank @Size(max = 100) String user, @NotBlank @Size(max = 200) String reason) {}

    /** A steward assigning a REVIEW claim's review to a user (blank: refused). */
    public record AssignReviewForm(@NotBlank @Size(max = 100) String user, @Size(max = 100) String assignee) {}

    /** A steward moving a claim to another person on the sheet. */
    public record ReassignForm(@NotBlank @Size(max = 100) String user, @NotNull Long personId) {}

    /**
     * A claim; {@code settledDue} is the due fixed when it was settled (null when not fixed);
     * {@code stated} whether the person's last statement bound it, to {@code statedDue}; {@code corrects}
     * the number of the claim a correction corrects; {@code dueBy} its due-by, fixed when created; {@code roundsOn} the date its rounding follows (its
     * own, or for a correction the date of the claim it corrects); {@code log} its status log, oldest
     * first, one line per status it has had ({@code <STATUS> by <user> on <date> due=<due>}); {@code proofs} its proofs count; {@code lockedBy} the user whose open editor locks it (none: unlocked); {@code deferredUntil}
     * the date it was last deferred until (none: never), deferred while open and the sheet's today is before it;
     * {@code deferredBound} whether it was deferred while a statement bound it (its deferral waits for the binding to end, then applies whatever its status);
     * {@code lateEntry} whether it was added while its period was soft-closed.
     */
    public record ClaimView(Long id, Long personId, String amount, LocalDate date, String note, ClaimStatus status,
                            String number, String settledDue, String openedBy, boolean stated, String statedDue,
                            String corrects, LocalDate roundsOn, LocalDate dueBy, List<String> log,
                            LocalDate deferredUntil, int proofs, String splitFrom, String lockedBy,
                            boolean lateEntry, LocalDate reminded, String ref, List<String> tags, String voidReason,
                            List<String> comments, Integer settleBatch, List<String> lines, Long addedSeq,
                            LocalDate reviewDay, boolean waived, Map<String, Integer> proofKinds, boolean held,
                            List<ShareView> shares, String reviewAssigned, LocalDate pendingDay,
                            boolean deferredBound) {
        public static ClaimView of(Claim c, LocalDate roundsOn, List<String> log) {
            return of(c, roundsOn, log, List.of());
        }

        public static ClaimView of(Claim c, LocalDate roundsOn, List<String> log, List<String> comments) {
            return of(c, roundsOn, log, comments, List.of());
        }

        /**
         * {@code comments}: its comments, oldest first, each {@code <user> on <date>: <text>};
         * {@code lines}: its lines, in the order added, each {@code <label> <qty> x <unit>}.
         */
        public static ClaimView of(Claim c, LocalDate roundsOn, List<String> log, List<String> comments,
                                   List<String> lines) {
            return of(c, roundsOn, log, comments, lines, List.of());
        }

        /** {@code shares}: who holds a share of it, in the order shared. */
        public static ClaimView of(Claim c, LocalDate roundsOn, List<String> log, List<String> comments,
                                   List<String> lines, List<ShareView> shares) {
            return new ClaimView(c.getId(), c.getPersonId(), c.getAmount().toPlainString(), c.getDate(), c.getNote(),
                    c.getStatus(), c.getNumber(),
                    c.getSettledDue() == null ? null : c.getSettledDue().toPlainString(),
                    c.getOpenedBy(), c.isStated(),
                    c.getStatedDue() == null ? null : c.getStatedDue().toPlainString(),
                    c.getCorrects(), roundsOn, c.getDueBy(), log, c.getDeferredUntil(), c.getProofs(), c.getSplitFrom(), c.getLockedBy(),
                    c.isLateEntry(), c.getReminded(), c.getRef(), c.getTags(), c.getVoidReason(), comments, c.getSettleBatch(), lines,
                    c.getAddedSeq(), c.getReviewDay(), c.isWaived(),
                    Map.of(ProofKind.RECEIPT, c.getReceiptProofs(), ProofKind.PHOTO, c.getPhotoProofs()), c.isHeld(),
                    shares, c.getReviewAssigned(), c.getPendingDay(), c.isDeferredBound());
        }
    }

    /** One holder of a share of a claim: the person, their name, and their share percent (two decimals). */
    public record ShareView(Long personId, String name, String share) {}

    /** Who shares a claim, the person on the sheet it is shared with, and their share percent (two decimals). */
    public record ShareForm(@NotBlank @Size(max = 100) String user, @NotNull Long personId,
                            @NotNull @Digits(integer = 3, fraction = 2) BigDecimal share) {}

    /** Who comments on a claim, and the comment (refused, 422, when empty). */
    public record CommentForm(@NotBlank @Size(max = 100) String user, @Size(max = 1000) String text) {}

    /**
     * A line added to a DRAFT claim: a label (required), a quantity (a whole number, at least 1) and
     * a unit amount (at most two decimals, not negative); otherwise 400.
     */
    public record LineForm(@NotBlank @Size(max = 100) String user,
                           @NotBlank @Size(max = 200) String label,
                           @NotBlank @Pattern(regexp = "\\s*[0-9]{1,6}\\s*") String qty,
                           @NotNull @PositiveOrZero @Digits(integer = 12, fraction = 2) BigDecimal unit) {}

    /** Who splits a claim, and the amount (above 0.00, below the claim's) split off it. */
    public record SplitForm(@NotBlank @Size(max = 100) String user,
                            @NotNull @Digits(integer = 12, fraction = 2) BigDecimal amount) {}

    /** The claims selected to open (or settle) together, and who does it. */
    public record BulkOpenForm(@NotNull @Size(max = 1000) List<@NotNull Long> ids,
                               @NotBlank @Size(max = 100) String user) {}

    /** The claims selected to move together, the person they move to, and who does it. */
    public record BulkReassignForm(@NotNull @Size(max = 1000) List<@NotNull Long> ids,
                                   @NotNull Long personId,
                                   @NotBlank @Size(max = 100) String user) {}

    /** The claims selected to re-date together, the new date (blank: the sheet's today), and who does it. */
    public record BulkRedateForm(@NotNull @Size(max = 1000) List<@NotNull Long> ids,
                                 LocalDate date,
                                 @NotBlank @Size(max = 100) String user) {}

    /** The claims selected to void together, the reason from the sheet's list (none: blank), and who does it. */
    public record BulkVoidForm(@NotNull @Size(max = 1000) List<@NotNull Long> ids,
                               @Size(max = 200) String reason,
                               @NotBlank @Size(max = 100) String user) {}

    private final ClaimService service;
    private final BulkVoidService bulkVoid;
    private final BulkRedateService bulkRedate;
    private final BulkReassignService bulkReassign;
    private final BulkOpenService bulkOpen;
    private final BulkSettleService bulkSettle;

    private final RoleService roles;
    private final SettleAsOfService settleAsOf;

    public ClaimController(ClaimService service, BulkOpenService bulkOpen, BulkSettleService bulkSettle,
                           BulkReassignService bulkReassign, BulkRedateService bulkRedate, BulkVoidService bulkVoid, RoleService roles,
                           SettleAsOfService settleAsOf) {
        this.settleAsOf = settleAsOf;
        this.bulkVoid = bulkVoid;
        this.bulkRedate = bulkRedate;
        this.bulkReassign = bulkReassign;
        this.roles = roles;
        this.service = service;
        this.bulkOpen = bulkOpen;
        this.bulkSettle = bulkSettle;
    }

    /**
     * Opens the selected claims in list order (people in list order, newest claim first within a
     * person); each that cannot be opened is left as it is. Answers how many were opened and refused.
     */
    @PostMapping("/claims/open")
    public BulkOpenService.Result openSelected(@PathVariable String sheetId, @Valid @RequestBody BulkOpenForm form) {
        return bulkOpen.open(sheetId, form.user(), form.ids());
    }

    /**
     * Settles the selected claims in list order (people in list order, newest claim first within a
     * person), each by the rules of settling one; one that goes PENDING counts as settled, one that
     * cannot be settled is left as it is. Answers how many were settled and refused.
     */
    @PostMapping("/claims/settle")
    public BulkSettleService.Result settleSelected(@PathVariable String sheetId, @Valid @RequestBody BulkOpenForm form) {
        return bulkSettle.settle(sheetId, form.user(), form.ids());
    }

    /**
     * Moves the selected claims to one person in list order (people in list order, newest claim
     * first within a person), each by the rules of moving one; one that cannot be moved is left as
     * it is. Answers how many were moved and refused.
     */
    @PostMapping("/claims/reassign")
    public BulkReassignService.Result reassignSelected(@PathVariable String sheetId, @Valid @RequestBody BulkReassignForm form) {
        return bulkReassign.reassign(sheetId, form.user(), form.ids(), form.personId());
    }

    /**
     * Re-dates the selected claims in list order (people in list order, newest claim first within a
     * person), each by the rules of re-dating one; one that cannot be re-dated is left as it is.
     * Answers how many were re-dated and refused.
     */
    @PostMapping("/claims/redate")
    public BulkRedateService.Result redateSelected(@PathVariable String sheetId, @Valid @RequestBody BulkRedateForm form) {
        return bulkRedate.redate(sheetId, form.user(), form.ids(), form.date());
    }

    /**
     * Voids the selected claims in list order (people in list order, newest claim first within a
     * person), each by the rules of voiding one; one that cannot be voided is left as it is.
     * Answers how many were voided and refused.
     */
    @PostMapping("/claims/void")
    public BulkVoidService.Result voidSelected(@PathVariable String sheetId, @Valid @RequestBody BulkVoidForm form) {
        return bulkVoid.voidSelected(sheetId, form.user(), form.ids(), form.reason());
    }

    /** Every tag ever used on the sheet's claims, in order: the sheet shows a due-total for each. */
    @GetMapping("/tags")
    public List<String> tags(@PathVariable String sheetId) {
        return service.tagsUsed(sheetId);
    }

    @GetMapping("/claims")
    public List<ClaimView> list(@PathVariable String sheetId) {
        List<Claim> all = service.list(sheetId);
        Map<String, LocalDate> dates = new HashMap<>();
        for (Claim c : all) {
            if (c.getNumber() != null) {
                dates.put(c.getPersonId() + "#" + c.getNumber(), c.getDate());
            }
        }
        Map<Long, List<String>> logs = new HashMap<>();
        for (ClaimLogEntry e : service.sheetLog(sheetId)) {
            logs.computeIfAbsent(e.getClaimId(), k -> new ArrayList<>()).add(e.line());
        }
        Map<Long, List<String>> comments = new HashMap<>();
        for (ClaimComment cc : service.sheetComments(sheetId)) {
            comments.computeIfAbsent(cc.getClaimId(), k -> new ArrayList<>()).add(cc.line());
        }
        Map<Long, List<String>> lines = new HashMap<>();
        for (ClaimLine l : service.sheetLines(sheetId)) {
            lines.computeIfAbsent(l.getClaimId(), k -> new ArrayList<>()).add(l.line());
        }
        Map<Long, List<ShareView>> shares = shareViews(sheetId, service.sheetShares(sheetId));
        return all.stream().map(c -> ClaimView.of(c, c.isCorrection() && c.getCorrects() != null
                ? dates.getOrDefault(c.getPersonId() + "#" + c.getCorrects(), c.getDate())
                : c.getDate(), logs.getOrDefault(c.getId(), List.of()),
                comments.getOrDefault(c.getId(), List.of()),
                lines.getOrDefault(c.getId(), List.of()),
                shares.getOrDefault(c.getId(), List.of()))).toList();
    }

    /** The shares by claim id, each in the order shared, named by their holder. */
    private Map<Long, List<ShareView>> shareViews(String sheetId, List<ClaimShare> all) {
        Map<Long, List<ShareView>> out = new HashMap<>();
        if (all.isEmpty()) {
            return out;
        }
        Map<Long, String> names = service.personNames(sheetId);
        for (ClaimShare s : all) {
            out.computeIfAbsent(s.getClaimId(), k -> new ArrayList<>()).add(new ShareView(s.getPersonId(),
                    names.getOrDefault(s.getPersonId(), ""), s.getShare().toPlainString()));
        }
        return out;
    }

    private ClaimView view(Claim c) {
        return ClaimView.of(c, service.roundsOn(c),
                service.log(c.getId()).stream().map(ClaimLogEntry::line).toList(),
                service.comments(c.getId()).stream().map(ClaimComment::line).toList(),
                service.lines(c.getId()).stream().map(ClaimLine::line).toList(),
                shareViews(c.getSheetId(), service.shares(c.getId())).getOrDefault(c.getId(), List.of()));
    }

    @PostMapping("/people/{personId}/claims")
    @ResponseStatus(HttpStatus.CREATED)
    public ClaimView add(@PathVariable String sheetId, @PathVariable Long personId,
                         @Valid @RequestBody ClaimForm form) {
        roles.requireEditor(sheetId, form.user());
        return view(service.add(sheetId, form.user(), personId, form.amount(), form.date(), form.note(),
                form.corrects(), form.ref(), form.tags()));
    }

    /** Edits a DRAFT claim; any other status is refused (409). */
    @PutMapping("/claims/{id}")
    public ClaimView edit(@PathVariable String sheetId, @PathVariable Long id,
                          @Valid @RequestBody ClaimForm form) {
        roles.requireEditor(sheetId, form.user());
        // A save that does not carry tags (the row's own amount) keeps the claim's tags.
        return view(service.edit(sheetId, form.user(), id, form.amount(), form.date(), form.note(),
                form.corrects(), form.ref(), form.tags(), form.tags() != null));
    }

    /**
     * Opens a claim's editor: locks it against other users' edits until saved or cancelled (or the
     * sheet's today changes). Refused (403) to a viewer, (409) for a claim that cannot be edited
     * (not a DRAFT, or in a closed period) and (423) while another user has it locked.
     */
    @PostMapping("/claims/{id}/lock")
    public ClaimView lock(@PathVariable String sheetId, @PathVariable Long id, @Valid @RequestBody StatusForm form) {
        roles.requireEditor(sheetId, form.user());
        return view(service.lock(sheetId, form.user(), id));
    }

    /** Cancels the user's editor on a claim, releasing their lock. */
    @PostMapping("/claims/{id}/unlock")
    public ClaimView unlock(@PathVariable String sheetId, @PathVariable Long id, @Valid @RequestBody StatusForm form) {
        return view(service.unlock(sheetId, form.user(), id));
    }

    /** Opens a DRAFT claim; any other status is refused (409). */
    @PostMapping("/claims/{id}/open")
    public ClaimView open(@PathVariable String sheetId, @PathVariable Long id, @Valid @RequestBody StatusForm form) {
        roles.requireEditor(sheetId, form.user());
        return view(service.changeStatus(sheetId, form.user(), id, ClaimStatus.OPEN));
    }

    /** Deletes a DRAFT claim; any other status, or a claim in a closed period, is refused (409). */
    @PostMapping("/claims/{id}/delete")
    public ClaimView delete(@PathVariable String sheetId, @PathVariable Long id, @Valid @RequestBody StatusForm form) {
        roles.requireEditor(sheetId, form.user());
        return view(service.delete(sheetId, form.user(), id));
    }

    /** Restores a DELETED claim to DRAFT on the sheet-today it was deleted; refused (409) otherwise. */
    @PostMapping("/claims/{id}/restore")
    public ClaimView restore(@PathVariable String sheetId, @PathVariable Long id, @Valid @RequestBody StatusForm form) {
        roles.requireEditor(sheetId, form.user());
        return view(service.restore(sheetId, form.user(), id));
    }

    /**
     * Settles an OPEN claim; any other status is refused (409), as is the user who opened it (403).
     * A clerk settling one whose due is above the clerk limit makes it PENDING instead. Given
     * {@code on}, it is settled as of that date (see {@link SettleAsOfService}).
     */
    @PostMapping("/claims/{id}/settle")
    public ClaimView settle(@PathVariable String sheetId, @PathVariable Long id, @Valid @RequestBody SettleForm form) {
        roles.requireEditor(sheetId, form.user());
        if (form.on() != null) {
            return view(settleAsOf.settle(sheetId, form.user(), id, form.on()));
        }
        return view(service.changeStatus(sheetId, form.user(), id, ClaimStatus.SETTLED));
    }

    /** A steward re-settles a SETTLED claim at its figure today; refused to anyone else (403), or when not SETTLED or in a closed period (409). */
    @PostMapping("/claims/{id}/resettle")
    public ClaimView resettle(@PathVariable String sheetId, @PathVariable Long id, @Valid @RequestBody StatusForm form) {
        roles.requireEditor(sheetId, form.user());
        return view(service.resettle(sheetId, form.user(), id));
    }

    /** A steward waives an OPEN or PENDING claim's late charge; refused to anyone else (403), or for any other status or a claim already waived (409). */
    @PostMapping("/claims/{id}/waive")
    public ClaimView waive(@PathVariable String sheetId, @PathVariable Long id, @Valid @RequestBody StatusForm form) {
        roles.requireEditor(sheetId, form.user());
        return view(service.waive(sheetId, form.user(), id));
    }

    /** Holds an OPEN or PENDING claim, or releases it when held; refused for any other status (409). */
    @PostMapping("/claims/{id}/hold")
    public ClaimView hold(@PathVariable String sheetId, @PathVariable Long id, @Valid @RequestBody StatusForm form) {
        roles.requireEditor(sheetId, form.user());
        return view(service.toggleHold(sheetId, form.user(), id));
    }

    /** A steward approves a PENDING claim (SETTLED); refused to a clerk or its opener (403), or when not PENDING (409). */
    @PostMapping("/claims/{id}/approve")
    public ClaimView approve(@PathVariable String sheetId, @PathVariable Long id, @Valid @RequestBody StatusForm form) {
        roles.requireEditor(sheetId, form.user());
        return view(service.approve(sheetId, form.user(), id));
    }

    /** A steward reviews a REVIEW claim (OPEN, numbered); refused to anyone else (403), or when not REVIEW (409). */
    @PostMapping("/claims/{id}/review")
    public ClaimView review(@PathVariable String sheetId, @PathVariable Long id, @Valid @RequestBody StatusForm form) {
        roles.requireEditor(sheetId, form.user());
        return view(service.review(sheetId, form.user(), id));
    }

    /** A steward assigns a REVIEW claim to a user; refused to anyone else (403), for a blank user (422), or when not REVIEW (409). */
    @PostMapping("/claims/{id}/assign-review")
    public ClaimView assignReview(@PathVariable String sheetId, @PathVariable Long id,
                                  @Valid @RequestBody AssignReviewForm form) {
        roles.requireEditor(sheetId, form.user());
        return view(service.assignReview(sheetId, form.user(), id, form.assignee()));
    }

    /** A steward rejects a PENDING claim with a reason (back to OPEN); refused to a clerk (403), or when not PENDING (409). */
    @PostMapping("/claims/{id}/reject")
    public ClaimView reject(@PathVariable String sheetId, @PathVariable Long id, @Valid @RequestBody RejectForm form) {
        roles.requireEditor(sheetId, form.user());
        return view(service.reject(sheetId, form.user(), id, form.reason()));
    }

    /**
     * A steward moves a DRAFT, OPEN or PENDING claim to another person; refused to a clerk (403), and
     * for a SETTLED or VOID claim (409).
     */
    @PostMapping("/claims/{id}/reassign")
    public ClaimView reassign(@PathVariable String sheetId, @PathVariable Long id, @Valid @RequestBody ReassignForm form) {
        roles.requireEditor(sheetId, form.user());
        return view(service.reassign(sheetId, form.user(), id, form.personId()));
    }

    /** Defers an OPEN claim until a date after the sheet's today; refused (409) otherwise, or in a closed period. */
    @PostMapping("/claims/{id}/defer")
    public ClaimView defer(@PathVariable String sheetId, @PathVariable Long id, @Valid @RequestBody DeferForm form) {
        roles.requireEditor(sheetId, form.user());
        return view(service.defer(sheetId, form.user(), id, form.until()));
    }

    /**
     * A steward re-dates an OPEN or PENDING claim; refused (403) to anyone else, and (409) for any
     * other status, a closed period (old or new date) or a date after its person's retirement.
     */
    @PostMapping("/claims/{id}/redate")
    public ClaimView redate(@PathVariable String sheetId, @PathVariable Long id, @Valid @RequestBody RedateForm form) {
        roles.requireEditor(sheetId, form.user());
        return view(service.redate(sheetId, form.user(), id, form.date()));
    }

    /**
     * A steward sets a DRAFT, OPEN or PENDING claim's due-by directly; refused (403) to anyone else,
     * and (409) for any other status or a closed period (old or new due-by).
     */
    @PostMapping("/claims/{id}/due-by")
    public ClaimView setDueBy(@PathVariable String sheetId, @PathVariable Long id, @Valid @RequestBody DueByForm form) {
        roles.requireEditor(sheetId, form.user());
        return view(service.setDueBy(sheetId, form.user(), id, form.dueBy()));
    }

    /** Raises a claim's proofs count by one; refused (409) for a SETTLED or VOID claim, or in a closed period. */
    @PostMapping("/claims/{id}/proof")
    public ClaimView addProof(@PathVariable String sheetId, @PathVariable Long id, @Valid @RequestBody ProofForm form) {
        roles.requireEditor(sheetId, form.user());
        String kind = form.kind() == null || form.kind().isBlank() ? null : form.kind();
        return view(service.addProof(sheetId, form.user(), id, kind));
    }

    /**
     * Splits an amount off an OPEN claim into a new OPEN claim; answers the new claim. Refused (409)
     * for any other status, a deferred claim, one in a closed period or an amount not above 0.00 and
     * below the claim's; (403) to a role that may not open a claim.
     */
    @PostMapping("/claims/{id}/split")
    @ResponseStatus(HttpStatus.CREATED)
    public ClaimView split(@PathVariable String sheetId, @PathVariable Long id, @Valid @RequestBody SplitForm form) {
        roles.requireEditor(sheetId, form.user());
        return view(service.split(sheetId, form.user(), id, form.amount()));
    }

    /**
     * Part-settles an OPEN claim: splits the amount off (as split) and settles the new claim at once
     * (as settle, PENDING over the clerk limit), the four-eyes and proof rules judged on the original.
     * Refused as a split or a settle would be, changing nothing.
     */
    @PostMapping("/claims/{id}/settle-part")
    @ResponseStatus(HttpStatus.CREATED)
    public ClaimView settlePart(@PathVariable String sheetId, @PathVariable Long id, @Valid @RequestBody SplitForm form) {
        roles.requireEditor(sheetId, form.user());
        return view(service.partSettle(sheetId, form.user(), id, form.amount()));
    }

    /**
     * Adds a line to a DRAFT claim, its amount becoming its lines' added up; refused (409) for any
     * other status or one in a closed period, (423) while another user has it locked, (403) to a viewer.
     */
    @PostMapping("/claims/{id}/lines")
    public ClaimView addLine(@PathVariable String sheetId, @PathVariable Long id, @Valid @RequestBody LineForm form) {
        roles.requireEditor(sheetId, form.user());
        return view(service.addLine(sheetId, form.user(), id, form.label(), Integer.parseInt(form.qty().strip()),
                form.unit()));
    }

    /**
     * Shares a claim with another person on the sheet; refused (422) for its own person, a person
     * already holding a share, a share not above 0.00 or taking its shares above 100.00, and a
     * SETTLED, VOID or DELETED claim; (403) to a viewer.
     */
    @PostMapping("/claims/{id}/shares")
    public ClaimView share(@PathVariable String sheetId, @PathVariable Long id, @Valid @RequestBody ShareForm form) {
        roles.requireEditor(sheetId, form.user());
        return view(service.share(sheetId, form.user(), id, form.personId(), form.share()));
    }

    /** Comments on a claim; refused (422) when empty, (403) to a viewer, (409) on an archived sheet. */
    @PostMapping("/claims/{id}/comments")
    public ClaimView comment(@PathVariable String sheetId, @PathVariable Long id, @Valid @RequestBody CommentForm form) {
        roles.requireEditor(sheetId, form.user());
        return view(service.comment(sheetId, form.user(), id, form.text()));
    }

    /** Reminds an OPEN or PENDING claim once per sheet-today; refused (409) otherwise, (403) to a viewer. */
    @PostMapping("/claims/{id}/remind")
    public ClaimView remind(@PathVariable String sheetId, @PathVariable Long id, @Valid @RequestBody StatusForm form) {
        roles.requireEditor(sheetId, form.user());
        return view(service.remind(sheetId, form.user(), id));
    }

    /**
     * Voids a DRAFT, OPEN or PENDING claim; a SETTLED or VOID one is refused (409). While the sheet has
     * void reasons, a void without one of them is refused (422).
     */
    @PostMapping("/claims/{id}/void")
    public ClaimView voidClaim(@PathVariable String sheetId, @PathVariable Long id, @Valid @RequestBody VoidForm form) {
        roles.requireEditor(sheetId, form.user());
        return view(service.changeStatus(sheetId, form.user(), id, ClaimStatus.VOID, form.reason()));
    }
}
