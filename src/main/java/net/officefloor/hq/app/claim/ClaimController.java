package net.officefloor.hq.app.claim;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import net.officefloor.hq.app.role.ViewerPasses;
import net.officefloor.hq.app.template.ClaimTemplateService;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The claims kept on a sheet: listing them, adding one for a person, editing one
 *  and moving one through its statuses. */
@RestController
@Validated
@RequestMapping("/api/sheets/{sheetId}")
public class ClaimController {

    /** A claim as the screen shows it: the amount with two decimals, the date as YYYY-MM-DD, its
     *  status, its number (null while a draft; kept once void) and the due fixed when it was settled
     *  (null when its due is live), and who opened it (null while a draft), whether it is bound by its person's last statement and the
     *  figure it is bound to (null when unbound, or n/a then), and the number of the claim it corrects (null unless
     *  a correction), and the date that decides how its live figures round (a correction: the date
     *  of the claim it corrects), and its status log lines, oldest first, and the user whose open
     *  editor holds it locked (null when none; a claim no longer a draft shows none), and its
     *  comments, oldest first, as {@code <user> on <date>: <text>}, and who last edited it (null if never),
     *  and the number of the bulk settle batch that settled it (null if none), and its lines, oldest
     *  first, as {@code <label> <qty> x <unit>}. */
    public record ClaimView(long id, long personId, String amount, LocalDate date, String note, ClaimStatus status,
            String number, String settledDue, String openedBy, boolean stated, String statedDue, String corrects,
            LocalDate roundingDate, LocalDate dueBy, List<String> log, boolean deferred, LocalDate deferredUntil,
            int proofs, String splitFrom, String lockedBy, boolean lateEntry, LocalDate reminded, String ref, List<String> tags,
            String voidReason, List<String> comments, String editedBy, Long settleBatch, List<String> lines,
            Long addedSeq, LocalDate reviewOn, boolean waived, int proofReceipts, int proofPhotos, boolean held,
            List<ClaimShareService.ShareView> shares, String reviewAssignee, LocalDate pendingOn) {
        /** {@code today}: the sheet's today, which decides whether the claim is still deferred (its
         *  deferred-until date stays shown once it has passed). */
        static ClaimView of(Claim c, LocalDate roundingDate, List<String> log, LocalDate today,
                List<String> comments, List<String> lines, List<ClaimShareService.ShareView> shares) {
            // A claim voided while deferred still shows as deferred until its deferred-until date
            // (a VOID claim counts in no total, so this changes no figure).
            boolean deferred = c.isDeferredOn(today) || (c.getStatus() == ClaimStatus.VOID
                    && c.getDeferredUntil() != null && today != null && today.isBefore(c.getDeferredUntil()));
            return new ClaimView(c.getId(), c.getPersonId(), c.getAmount().setScale(2).toPlainString(),
                    c.getDate(), c.getNote(), c.getStatus(), c.getNumber(),
                    c.getSettledDue() == null ? null : c.getSettledDue().setScale(2).toPlainString(),
                    c.getOpenedBy(), c.isStated(),
                    c.getStatedDue() == null ? null : c.getStatedDue().setScale(2).toPlainString(),
                    c.getCorrects(), roundingDate, c.getDueBy(), log, deferred, c.getDeferredUntil(),
                    c.getProofs(), c.getSplitFrom(),
                    c.getStatus() == ClaimStatus.DRAFT ? c.getLockedBy() : null, c.isLateEntry(),
                    c.getRemindedOn(), c.getRef(),
                    c.getTags().isEmpty() ? List.of() : List.of(c.getTags().split(",")),
                    c.getVoidReason(), comments, c.getEditedBy(), c.getSettleBatch(), lines,
                    c.getAddedSeq(), c.getReviewOn(), c.isWaived(), c.getProofReceipts(), c.getProofPhotos(), c.isHeld(),
                    shares, c.getReviewAssignee(), c.getPendingOn());
        }
    }

    /** An amount is required, with up to two decimals; a negative one is a correction and needs the
     *  number of the SETTLED claim of the same person it corrects. A missing date takes the sheet's
     *  today; the note may be empty; the external reference is trimmed, blank being none. */
    public record ClaimRequest(
            @NotNull @Digits(integer = 12, fraction = 2) BigDecimal amount,
            LocalDate date,
            @Size(max = 1000) String note,
            @Size(max = 220) @jakarta.validation.constraints.Pattern(regexp = "\\s*[A-Za-z0-9_.-]*\\s*") String corrects,
            @Size(max = 220) @Pattern(regexp = "[^\\r\\n]*") String ref,
            @Size(max = 900) @Pattern(regexp = "[^\\r\\n]*") String tags) {}

    /** The quick-add bar: a name (required, as for a person) and an amount (as for a claim). */
    public record QuickAddRequest(
            @NotBlank @Size(max = 200) String name,
            @NotNull @DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal amount) {}

    /** The claims selected for a bulk open, by id. */
    public record BulkOpenRequest(@NotNull @Size(max = 10000) List<@NotNull Long> ids) {}

    private final ClaimService service;
    private final QuickAddService quickAdd;
    private final BulkOpenService bulkOpen;
    private final BulkSettleService bulkSettle;
    private final BulkReassignService bulkReassign;
    private final BulkRedateService bulkRedate;
    private final BulkVoidService bulkVoid;
    private final PasteClaimsService paste;
    private final ClaimTemplateService templates;
    private final net.officefloor.hq.app.sheet.SheetService sheets;
    private final net.officefloor.hq.app.asof.AsOfView asOf;
    private final ClaimShareService claimShares;

    public ClaimController(ClaimService service, QuickAddService quickAdd, BulkOpenService bulkOpen,
            BulkSettleService bulkSettle, BulkReassignService bulkReassign, BulkRedateService bulkRedate,
            BulkVoidService bulkVoid, PasteClaimsService paste, ClaimTemplateService templates,
            net.officefloor.hq.app.sheet.SheetService sheets, net.officefloor.hq.app.asof.AsOfView asOf,
            ClaimShareService claimShares) {
        this.claimShares = claimShares;
        this.sheets = sheets;
        this.asOf = asOf;
        this.bulkVoid = bulkVoid;
        this.bulkRedate = bulkRedate;
        this.templates = templates;
        this.bulkReassign = bulkReassign;
        this.paste = paste;
        this.service = service;
        this.quickAdd = quickAdd;
        this.bulkOpen = bulkOpen;
        this.bulkSettle = bulkSettle;
    }

    /** The claims selected for a bulk move, by id, and the person they move to. */
    public record BulkReassignRequest(@NotNull @Size(max = 10000) List<@NotNull Long> ids, @NotNull Long personId) {}

    /** Moves each selected claim that can be moved to the person, in list order; the rest are left as they are. */
    @ViewerPasses
    @PostMapping("/claims/reassign")
    public BulkReassignService.Result reassignAll(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid BulkReassignRequest body) {
        return bulkReassign.reassign(sheetId, user.trim(), body.ids(), body.personId());
    }

    /** The claims selected for a bulk re-date, by id, and the new date (none is refused for each). */
    public record BulkRedateRequest(@NotNull @Size(max = 10000) List<@NotNull Long> ids, LocalDate date) {}

    /** Re-dates each selected claim that can be re-dated, in list order; the rest are left as they are. */
    @ViewerPasses
    @PostMapping("/claims/redate")
    public BulkRedateService.Result redateAll(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid BulkRedateRequest body) {
        return bulkRedate.redate(sheetId, user.trim(), body.ids(), body.date());
    }

    /** The claims selected for a bulk void, by id, and the reason from the sheet's list (none: null or blank). */
    public record BulkVoidRequest(@NotNull @Size(max = 10000) List<@NotNull Long> ids, @Size(max = 200) String reason) {}

    /** Voids each selected claim that can be voided, in list order; the rest are left as they are. */
    @ViewerPasses
    @PostMapping("/claims/void")
    public BulkVoidService.Result voidAll(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid BulkVoidRequest body) {
        return bulkVoid.voidAll(sheetId, user.trim(), body.ids(), body.reason());
    }

    /** Settles each selected claim that can be settled, in list order; the rest are left as they are. */
    @ViewerPasses
    @PostMapping("/claims/settle")
    public BulkSettleService.Result settleAll(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid BulkOpenRequest body) {
        return bulkSettle.settle(sheetId, user.trim(), body.ids());
    }

    /** Opens each selected claim that can be opened, in list order; the rest are left as they are. */
    @ViewerPasses
    @PostMapping("/claims/open")
    public BulkOpenService.Result openAll(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid BulkOpenRequest body) {
        return bulkOpen.open(sheetId, user.trim(), body.ids());
    }

    /** Adds a DRAFT claim dated the sheet's today with an empty note for the named person, adding
     *  them with grade A first when the name is not on the sheet. */
    @PostMapping("/quick-add")
    public ClaimView quickAdd(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid QuickAddRequest body) {
        Claim c = quickAdd.quickAdd(sheetId, user.trim(), body.name(), body.amount());
        return ClaimView.of(c, c.getDate(), service.logLines(sheetId, c.getId()), service.today(sheetId, user.trim()),
                service.commentLines(sheetId, c.getId()), service.lineTexts(sheetId, c.getId()),
                claimShares.sharesOf(sheetId, c.getId()));
    }

    /** The paste box: lines of name,amount,date,note, one claim per line, opened. */
    public record PasteRequest(@NotNull @Size(max = 200000) String text) {}

    /** Adds (or updates a matching DRAFT) and opens a claim per pasted line, in order, or none when any line is refused. */
    @PostMapping("/claims/paste")
    public PasteClaimsService.Result paste(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid PasteRequest body) {
        return paste.paste(sheetId, user.trim(), body.text());
    }

    /** Every tag ever used on the sheet's claims, in tag order. */
    @GetMapping("/tags")
    public List<String> tags(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user) {
        return service.tagsUsed(sheetId, user.trim());
    }

    @GetMapping("/claims")
    public List<ClaimView> list(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user) {
        List<Claim> all = service.list(sheetId, user.trim());
        java.util.Map<Long, List<String>> logs = service.logLines(sheetId);
        java.util.Map<Long, List<String>> comments = service.commentLines(sheetId);
        java.util.Map<Long, List<String>> lines = service.lineTexts(sheetId);
        java.util.Map<Long, List<ClaimShareService.ShareView>> shares = claimShares.sharesByClaim(sheetId);
        LocalDate today = service.today(sheetId, user.trim());
        return all.stream().map(c -> ClaimView.of(c, Claim.roundingDate(c, all), logs.getOrDefault(c.getId(), List.of()), today,
                comments.getOrDefault(c.getId(), List.of()), lines.getOrDefault(c.getId(), List.of()),
                shares.getOrDefault(c.getId(), List.of())))
                .toList();
    }

    @PostMapping("/people/{personId}/claims")
    public ClaimView add(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @PathVariable long personId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid ClaimRequest body) {
        return view(sheetId, user.trim(), service.add(sheetId, user.trim(), personId, body.amount(), body.date(), body.note(), body.corrects(), body.ref(), body.tags()));
    }

    /** The template a claim is made from, by name. */
    public record FromTemplateRequest(@NotBlank @Size(max = 200) String name) {}

    /** Adds a DRAFT claim for the person with the named template's amount and note as they are now,
     *  dated as a claim with no date, by every rule of the claim form. */
    @PostMapping("/people/{personId}/claims/from-template")
    public ClaimView addFromTemplate(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @PathVariable long personId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid FromTemplateRequest body) {
        return view(sheetId, user.trim(), templates.addClaim(sheetId, user.trim(), personId, body.name()));
    }

    @PutMapping("/claims/{id}")
    public ClaimView update(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid ClaimRequest body) {
        return view(sheetId, user.trim(), service.update(sheetId, user.trim(), id, body.amount(), body.date(), body.note(), body.corrects(), body.ref(), body.tags()));
    }

    /** Opens the claim's editor for the user, locking the claim against other users' edits. */
    @PostMapping("/claims/{id}/edit")
    public ClaimView edit(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user) {
        return view(sheetId, user.trim(), service.lockForEdit(sheetId, user.trim(), id));
    }

    /** Cancels the user's editor on the claim, releasing the lock the user holds on it. */
    @PostMapping("/claims/{id}/cancel")
    public ClaimView cancelEdit(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user) {
        return view(sheetId, user.trim(), service.unlockForEdit(sheetId, user.trim(), id));
    }

    /** The claim's timeline: the audit lines about it, newest first, as the file holds them. */
    @GetMapping("/claims/{id}/timeline")
    public List<String> timeline(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user) {
        return service.timeline(sheetId, user.trim(), id);
    }

    @PostMapping("/claims/{id}/open")
    public ClaimView open(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user) {
        return view(sheetId, user.trim(), service.changeStatus(sheetId, user.trim(), id, ClaimStatus.OPEN));
    }

    /** A steward reviews a REVIEW claim: it becomes OPEN, taking its number. */
    @PostMapping("/claims/{id}/review")
    public ClaimView review(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user) {
        return view(sheetId, user.trim(), service.review(sheetId, user.trim(), id));
    }

    /** The date a claim is settled as of (none: the sheet's today, as it stands). */
    public record SettleRequest(LocalDate on) {}

    /** Settles a claim; as of a date on or before the sheet's today, the figure frozen is its due as
     *  it stood at the end of that date (as the as-of view works it out). A date after the sheet's
     *  today, or a claim the sheet did not have then, is refused (409). */
    @PostMapping("/claims/{id}/settle")
    public ClaimView settle(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody(required = false) SettleRequest body) {
        LocalDate on = body == null ? null : body.on();
        if (on != null) {
            if (on.isAfter(sheets.today(sheetId, user.trim()))) {
                throw new org.springframework.web.server.ResponseStatusException(
                        org.springframework.http.HttpStatus.CONFLICT,
                        "a claim cannot be settled as of a date after the sheet's today");
            }
            ClaimService.DueThen then = asOf.as(sheetId, on, () -> service.dueThen(sheetId, id));
            return view(sheetId, user.trim(), service.settleAsOf(sheetId, user.trim(), id, on, then));
        }
        return view(sheetId, user.trim(), service.changeStatus(sheetId, user.trim(), id, ClaimStatus.SETTLED));
    }

    /** The reason a claim is voided with, from the sheet's list; none (null or blank) when not given. */
    public record VoidRequest(@Size(max = 200) String reason) {}

    /** Voids a claim; while the sheet's list of void reasons is not empty, with a reason from it. */
    @PostMapping("/claims/{id}/void")
    public ClaimView voidClaim(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody(required = false) @Valid VoidRequest body) {
        return view(sheetId, user.trim(), service.changeStatus(sheetId, user.trim(), id, ClaimStatus.VOID,
                body == null ? null : body.reason()));
    }

    /** Deletes a DRAFT claim (not one dated in a closed period). */
    @PostMapping("/claims/{id}/delete")
    public ClaimView delete(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user) {
        return view(sheetId, user.trim(), service.delete(sheetId, user.trim(), id));
    }

    /** Restores a DELETED claim to a DRAFT, on the sheet's today it was deleted. */
    @PostMapping("/claims/{id}/restore")
    public ClaimView restore(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user) {
        return view(sheetId, user.trim(), service.restore(sheetId, user.trim(), id));
    }

    /** The date an OPEN claim is deferred until: required, after the sheet's today. */
    public record DeferRequest(LocalDate until) {}

    /** Defers an OPEN claim until a date after the sheet's today. */
    @PostMapping("/claims/{id}/defer")
    public ClaimView defer(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid DeferRequest body) {
        return view(sheetId, user.trim(), service.defer(sheetId, user.trim(), id, body.until()));
    }

    /** The new date a claim is re-dated to: required. */
    public record RedateRequest(LocalDate date) {}

    /** A steward re-dates an OPEN or PENDING claim. */
    @PostMapping("/claims/{id}/redate")
    public ClaimView redate(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid RedateRequest body) {
        return view(sheetId, user.trim(), service.redate(sheetId, user.trim(), id, body.date()));
    }

    /** The due-by a steward sets a claim to: required. */
    public record DueByRequest(LocalDate dueBy) {}

    /** A steward sets a DRAFT, OPEN or PENDING claim's due-by directly. */
    @PostMapping("/claims/{id}/due-by")
    public ClaimView setDueBy(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid DueByRequest body) {
        return view(sheetId, user.trim(), service.setDueBy(sheetId, user.trim(), id, body.dueBy()));
    }

    /** Holds an OPEN or PENDING claim, or releases a held one. */
    @PostMapping("/claims/{id}/hold")
    public ClaimView hold(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user) {
        return view(sheetId, user.trim(), service.toggleHold(sheetId, user.trim(), id));
    }

    /** The user a REVIEW claim's review is assigned to. */
    public record AssignReviewRequest(@Size(max = 100) String user) {}

    /** A steward assigns a REVIEW claim's review to a user. */
    @PostMapping("/claims/{id}/review-assign")
    public ClaimView assignReview(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody(required = false) @Valid AssignReviewRequest body) {
        return view(sheetId, user.trim(), service.assignReview(sheetId, user.trim(), id, body == null ? null : body.user()));
    }

    /** A steward waives an OPEN or PENDING claim's late charge. */
    @PostMapping("/claims/{id}/waive")
    public ClaimView waive(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user) {
        return view(sheetId, user.trim(), service.waive(sheetId, user.trim(), id));
    }

    /** A proof's kind: receipt or photo; null or blank when none is chosen (a receipt). */
    public record ProofRequest(@Pattern(regexp = "\\s*|receipt|photo") String kind) {}

    /** Raises the claim's proofs count by one (not on a SETTLED or VOID claim, nor one dated in a closed period). */
    @PostMapping("/claims/{id}/proof")
    public ClaimView addProof(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody(required = false) @Valid ProofRequest body) {
        return view(sheetId, user.trim(), service.addProof(sheetId, user.trim(), id, body == null ? null : body.kind()));
    }

    /** Writes a reminder for an OPEN or PENDING claim, once per sheet's today. */
    @PostMapping("/claims/{id}/remind")
    public ClaimView remind(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user) {
        return view(sheetId, user.trim(), service.remind(sheetId, user.trim(), id));
    }

    /** A comment on a claim: one line; a blank one is refused by the service. */
    public record CommentRequest(@Size(max = 1000) @Pattern(regexp = "[^\\r\\n]*") String text) {}

    /** Adds a comment to a claim, by the user on the sheet's today. */
    @PostMapping("/claims/{id}/comments")
    public ClaimView addComment(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid CommentRequest body) {
        return view(sheetId, user.trim(), service.addComment(sheetId, user.trim(), id, body.text()));
    }

    /** A line of a claim: a label (one line; a blank one is refused by the service), a whole
     *  quantity of at least 1 and a unit amount of at least 0.00 with up to two decimals. */
    public record LineRequest(
            @Size(max = 200) @Pattern(regexp = "[^\\r\\n]*") String label,
            @NotNull @jakarta.validation.constraints.Min(1) @jakarta.validation.constraints.Max(1000000) Integer qty,
            @NotNull @DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal unit) {}

    /** Adds a line to a DRAFT claim, whose amount becomes the total of its lines. */
    @PostMapping("/claims/{id}/lines")
    public ClaimView addLine(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid LineRequest body) {
        return view(sheetId, user.trim(), service.addLine(sheetId, user.trim(), id, body.label(), body.qty(), body.unit()));
    }

    /** A steward approves a PENDING claim: it becomes SETTLED (not by the user who opened it). */
    @PostMapping("/claims/{id}/approve")
    public ClaimView approve(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user) {
        return view(sheetId, user.trim(), service.approve(sheetId, user.trim(), id));
    }

    /** A steward re-settles a SETTLED claim: its due frozen again at its figure today as an open,
     *  unbound claim. */
    @PostMapping("/claims/{id}/resettle")
    public ClaimView resettle(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user) {
        return view(sheetId, user.trim(), service.resettle(sheetId, user.trim(), id));
    }

    /** Why a steward rejects a PENDING claim: required, one line. */
    public record RejectRequest(@NotBlank @Size(max = 500) @Pattern(regexp = "[^\\r\\n]*") String reason) {}

    /** A steward rejects a PENDING claim with a reason: it goes back to OPEN. */
    @PostMapping("/claims/{id}/reject")
    public ClaimView reject(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid RejectRequest body) {
        return view(sheetId, user.trim(), service.reject(sheetId, user.trim(), id, body.reason()));
    }

    /** The amount split off an OPEN claim: required, up to two decimals. */
    public record SplitRequest(@NotNull @Digits(integer = 12, fraction = 2) BigDecimal amount) {}

    /** Splits an amount off an OPEN claim into a new OPEN claim; answers the new claim. */
    @PostMapping("/claims/{id}/split")
    public ClaimView split(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid SplitRequest body) {
        return view(sheetId, user.trim(), service.split(sheetId, user.trim(), id, body.amount()));
    }

    /** Part-settles an OPEN claim: splits the amount off into a new claim and settles that claim at
     *  once; answers the new claim. */
    @PostMapping("/claims/{id}/settle-part")
    public ClaimView settlePart(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid SplitRequest body) {
        return view(sheetId, user.trim(), service.partSettle(sheetId, user.trim(), id, body.amount()));
    }

    /** The person, on the same sheet, a claim is moved to. */
    public record ReassignRequest(@NotNull Long personId) {}

    /** A steward moves a DRAFT, OPEN or PENDING claim to another person on the sheet. */
    @PostMapping("/claims/{id}/reassign")
    public ClaimView reassign(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid ReassignRequest body) {
        return view(sheetId, user.trim(), service.reassign(sheetId, user.trim(), id, body.personId()));
    }

    private ClaimView view(String sheetId, String user, Claim c) {
        return ClaimView.of(c, service.roundingDate(sheetId, c), service.logLines(sheetId, c.getId()),
                service.today(sheetId, user), service.commentLines(sheetId, c.getId()),
                service.lineTexts(sheetId, c.getId()), claimShares.sharesOf(sheetId, c.getId()));
    }

    /** The person a claim is shared with and their share percent: above 0.00, two decimals. */
    public record ShareRequest(@NotNull Long personId,
            @NotNull @DecimalMin(value = "0.00", inclusive = false) @Digits(integer = 3, fraction = 2) BigDecimal share) {}

    /** Shares a claim with another person on the sheet (not a SETTLED, VOID or DELETED claim). */
    @PostMapping("/claims/{id}/share")
    public ClaimView share(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid ShareRequest body) {
        return view(sheetId, user.trim(), claimShares.share(sheetId, user.trim(), id, body.personId(), body.share()));
    }
}
