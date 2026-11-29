package net.officefloor.hq.app.claims;

import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.session.CurrentUser;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** People's claims on a sheet: listed newest first, added from a person's row and edited through the same form. */
@RestController
@RequestMapping("/api/sheets/{sheet}")
public class ClaimController {

    /** A claim as the screen shows it: the amount with two decimals, the date as YYYY-MM-DD, its status, its number (null when none),
     *  the due fixed when it was settled (null when not settled, or settled while its grade had no rate), and who opened it
     *  (null when never opened), who last edited it (null when never edited), whether its person's latest statement bound it and the figure it bound it to
     *  (null when unbound, or bound while n/a), and the date that decides how its live figures round (its own date, or for a
     *  correction the date of the claim it corrects). */
    public record ClaimView(long id, long personId, String amount, String date, String note, ClaimStatus status,
                            String number, String settledDue, String openedBy, boolean stated,
                            String statedDue, String corrects, String roundDate, String dueBy,
                            List<String> log, boolean deferred, String deferredUntil, int proofs,
                            int proofsReceipt, int proofsPhoto,
                            String splitFrom, String lockedBy, boolean lateEntry, String remindedOn, String ref,
                            List<String> tags, String voidReason, List<String> comments, String editedBy,
                            Integer settleBatch, List<String> lines, long addedSeq, String reviewOn,
                            boolean waived, boolean held, List<ShareView> shares, String reviewAssigned,
                            String pendingOn) {
        static ClaimView of(Claim c, LocalDate roundDate, List<String> log, LocalDate today, List<String> comments,
                            List<String> lines) {
            boolean deferred = c.deferredOn(today);
            return new ClaimView(c.getId(), c.getPersonId(), c.getAmount().setScale(2, RoundingMode.UNNECESSARY).toPlainString(),
                    c.getDate().toString(), c.getNote(), c.getStatus(), c.getNumber(),
                    c.getSettledDue() == null ? null : c.getSettledDue().setScale(2, RoundingMode.UNNECESSARY).toPlainString(),
                    c.getOpenedBy(), c.isStated(),
                    c.getStatedDue() == null ? null : c.getStatedDue().setScale(2, RoundingMode.UNNECESSARY).toPlainString(),
                    c.getCorrects(), roundDate.toString(), c.getDueBy().toString(), log,
                    deferred, c.getDeferredUntil() == null ? null : c.getDeferredUntil().toString(), c.getProofs(),
                    c.proofsOf(ProofKind.RECEIPT), c.proofsOf(ProofKind.PHOTO),
                    c.getSplitFrom(), c.lockedByOn(today), c.isLateEntry(),
                    c.getRemindedOn() == null ? null : c.getRemindedOn().toString(), c.getRef(),
                    c.getTags(), c.getVoidReason(), comments, c.getEditedBy(), c.getSettleBatch(), lines,
                    c.getAddedSeq(), c.getReviewOn() == null ? null : c.getReviewOn().toString(),
                    c.isWaived(), c.isHeld(), c.getShares().stream().map(s -> new ShareView(s.getPersonId(),
                            s.getShare().setScale(2, RoundingMode.UNNECESSARY).toPlainString())).toList(),
                    c.getReviewAssigned(), c.getPendingOn() == null ? null : c.getPendingOn().toString());
        }
    }

    /** A share of a claim as the screen shows it: the holder and their percent (two decimals). */
    public record ShareView(long personId, String share) {}

    /** An amount with up to two decimals — negative for a correction, which names by number the claim it corrects in
     *  {@code corrects} (blank: none); a blank date takes the sheet's today; an external reference (trimmed; blank:
     *  none; absent on an edit: kept as it is). */
    public record ClaimForm(@NotNull @Pattern(regexp = "\\s*-?\\d{1,10}(\\.\\d{1,2})?\\s*") String amount,
                            @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2})?\\s*") String date,
                            @Size(max = 1000) String note,
                            @Size(max = 220) String corrects,
                            @Size(max = 200) String ref,
                            @Size(max = 1000) String tags) {
        BigDecimal amountValue() { return new BigDecimal(amount.trim()); }
        String correctsValue() { return corrects == null || corrects.isBlank() ? null : corrects.trim(); }
    }

    private static final String ID = "[A-Za-z0-9._-]{1,200}";

    /** The quick-add bar: a person's name (added with grade A when not on the sheet) and an amount. */
    public record QuickAddForm(@NotBlank @Size(max = 200) String name,
                               @NotNull @Pattern(regexp = "\\s*\\d{1,10}(\\.\\d{1,2})?\\s*") String amount) {
        BigDecimal amountValue() { return new BigDecimal(amount.trim()); }
    }

    /** The claims selected to open together. */
    public record BulkOpenForm(@NotNull @Size(max = 10000) List<@NotNull Long> ids) {}

    private final ClaimService service;
    private final QuickAddService quickAdd;
    private final BulkOpenService bulkOpen;
    private final BulkSettleService bulkSettle;
    private final BulkReassignService bulkReassign;
    private final BulkRedateService bulkRedate;
    private final BulkVoidService bulkVoid;
    private final PasteClaimsService paste;

    private final ClaimFigures figures;
    private final SheetService sheets;
    private final SettleAsOf settleAsOf;

    public ClaimController(ClaimService service, QuickAddService quickAdd, BulkOpenService bulkOpen,
                           BulkSettleService bulkSettle, BulkReassignService bulkReassign, BulkRedateService bulkRedate, BulkVoidService bulkVoid, ClaimFigures figures, PasteClaimsService paste,
                           SheetService sheets, SettleAsOf settleAsOf) {
        this.settleAsOf = settleAsOf;
        this.sheets = sheets;
        this.paste = paste;
        this.bulkSettle = bulkSettle;
        this.bulkReassign = bulkReassign;
        this.bulkRedate = bulkRedate;
        this.bulkVoid = bulkVoid;
        this.service = service;
        this.bulkOpen = bulkOpen;
        this.quickAdd = quickAdd;
        this.figures = figures;
    }

    ClaimView view(Claim c) {
        return ClaimView.of(c, figures.roundDate(c), service.logLines(c.getSheetId(), c.getId()),
                sheets.today(c.getSheetId()), service.commentLines(c.getSheetId(), c.getId()),
                service.lineLines(c.getSheetId(), c.getId()));
    }

    /** Quick-add a DRAFT claim, dated the sheet's today with an empty note, for the named person. */
    @PostMapping("/quick-add")
    public ClaimView quickAdd(@PathVariable @Pattern(regexp = ID) String sheet,
                              @Valid @RequestBody QuickAddForm body, HttpSession session) {
        String user = CurrentUser.require(session);
        return view(quickAdd.quickAdd(sheet, user, body.name(), body.amountValue()));
    }

    /** The paste box: lines of name,amount,date,note. */
    public record PasteForm(@NotNull @Size(max = 200000) String text) {}

    /** How many lines of a paste went through. */
    public record PasteResult(int added) {}

    /** Paste lines of claims: each added (or a matching DRAFT updated) and opened, in order; any refused line refuses them all. */
    @PostMapping("/claims/paste")
    public PasteResult paste(@PathVariable @Pattern(regexp = ID) String sheet,
                             @Valid @RequestBody PasteForm body, HttpSession session) {
        return new PasteResult(paste.paste(sheet, CurrentUser.require(session), body.text()));
    }

    /** A quick-add that raced another to add the same new name is caught by the store's unique key: refused. */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<Void> nameInUse(DataIntegrityViolationException e) {
        return ResponseEntity.status(HttpStatus.CONFLICT).build();
    }

    @GetMapping("/claims")
    public List<ClaimView> list(@PathVariable @Pattern(regexp = ID) String sheet, HttpSession session) {
        CurrentUser.require(session);
        List<Claim> all = service.list(sheet);
        Map<String, LocalDate> dateByNumber = new HashMap<>();
        all.stream().filter(c -> c.getNumber() != null).forEach(c -> dateByNumber.put(c.getNumber(), c.getDate()));
        Map<Long, List<String>> logs = service.logLines(sheet);
        Map<Long, List<String>> comments = service.commentLines(sheet);
        Map<Long, List<String>> lines = service.lineLines(sheet);
        LocalDate today = sheets.today(sheet);
        return all.stream().map(c -> ClaimView.of(c, c.getCorrects() == null ? c.getDate()
                : dateByNumber.getOrDefault(c.getCorrects(), c.getDate()), logs.getOrDefault(c.getId(), List.of()),
                today, comments.getOrDefault(c.getId(), List.of()), lines.getOrDefault(c.getId(), List.of()))).toList();
    }

    /** Every tag ever used on the sheet, sorted. */
    @GetMapping("/tags")
    public List<String> tags(@PathVariable @Pattern(regexp = ID) String sheet, HttpSession session) {
        CurrentUser.require(session);
        return service.tagsUsed(sheet);
    }

    @PostMapping("/people/{personId}/claims")
    public ClaimView add(@PathVariable @Pattern(regexp = ID) String sheet, @PathVariable long personId,
                         @Valid @RequestBody ClaimForm body, HttpSession session) {
        String user = CurrentUser.require(session);
        return view(service.add(sheet, user, personId, body.amountValue(), body.date(), body.note(), body.correctsValue(), body.ref(), body.tags()));
    }

    @PutMapping("/claims/{id}")
    public ClaimView update(@PathVariable @Pattern(regexp = ID) String sheet, @PathVariable long id,
                            @Valid @RequestBody ClaimForm body, HttpSession session) {
        String user = CurrentUser.require(session);
        return view(service.update(sheet, user, id, body.amountValue(), body.date(), body.note(), body.correctsValue(), body.ref(), body.tags()));
    }

    /** Open a claim's editor: lock it for every other user until it is saved or cancelled, or today changes. */
    @PostMapping("/claims/{id}/lock")
    public ClaimView lock(@PathVariable @Pattern(regexp = ID) String sheet, @PathVariable long id, HttpSession session) {
        return view(service.lock(sheet, CurrentUser.require(session), id));
    }

    /** Cancel a claim's editor: release the user's lock on it. */
    @PostMapping("/claims/{id}/unlock")
    public ClaimView unlock(@PathVariable @Pattern(regexp = ID) String sheet, @PathVariable long id, HttpSession session) {
        return view(service.unlock(sheet, CurrentUser.require(session), id));
    }

    /** Open a DRAFT claim. */
    @PostMapping("/claims/{id}/open")
    public ClaimView open(@PathVariable @Pattern(regexp = ID) String sheet, @PathVariable long id, HttpSession session) {
        return view(service.changeStatus(sheet, CurrentUser.require(session), id, ClaimStatus.OPEN));
    }

    /** Delete a DRAFT claim: it is DELETED and counts nowhere. */
    @PostMapping("/claims/{id}/delete")
    public ClaimView delete(@PathVariable @Pattern(regexp = ID) String sheet, @PathVariable long id, HttpSession session) {
        return view(service.delete(sheet, CurrentUser.require(session), id));
    }

    /** Restore a DELETED claim, on the sheet-today it was deleted: it is a DRAFT again. */
    @PostMapping("/claims/{id}/restore")
    public ClaimView restore(@PathVariable @Pattern(regexp = ID) String sheet, @PathVariable long id, HttpSession session) {
        return view(service.restore(sheet, CurrentUser.require(session), id));
    }

    /** Open the selected claims together, in list order; each that cannot be opened is left as it is. */
    @PostMapping("/claims/bulk-open")
    public BulkOpenService.Result bulkOpen(@PathVariable @Pattern(regexp = ID) String sheet,
                                           @Valid @RequestBody BulkOpenForm body, HttpSession session) {
        return bulkOpen.open(sheet, CurrentUser.require(session), body.ids());
    }

    /** Settle the selected claims together, in list order, each by the rules of settling one claim; each that
     *  cannot be settled is left as it is (one that goes to PENDING counts as settled). */
    @PostMapping("/claims/bulk-settle")
    public BulkSettleService.Result bulkSettle(@PathVariable @Pattern(regexp = ID) String sheet,
                                               @Valid @RequestBody BulkOpenForm body, HttpSession session) {
        return bulkSettle.settle(sheet, CurrentUser.require(session), body.ids());
    }

    public record BulkReassignForm(@NotNull @Size(max = 10000) List<@NotNull Long> ids, @NotNull Long personId) {}

    /** Move the selected claims to one person together, in list order, each by the rules of moving one claim; each
     *  that cannot be moved is left as it is. */
    @PostMapping("/claims/bulk-reassign")
    public BulkReassignService.Result bulkReassign(@PathVariable @Pattern(regexp = ID) String sheet,
                                                   @Valid @RequestBody BulkReassignForm body, HttpSession session) {
        return bulkReassign.reassign(sheet, CurrentUser.require(session), body.ids(), body.personId());
    }

    /** Settle an OPEN claim (PENDING instead when a clerk settles it above the clerk limit). */
    /** The date a claim is settled as of (blank or absent: now). */
    public record SettleForm(@Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2})?\\s*") String on) {
        LocalDate onValue() {
            if (on == null || on.isBlank()) return null;
            try {
                return LocalDate.parse(on.trim());
            } catch (java.time.DateTimeException e) {
                throw new org.springframework.web.server.ResponseStatusException(
                        org.springframework.http.HttpStatus.BAD_REQUEST, "not a date");
            }
        }
    }

    /** Settle an OPEN claim; with a date on or before the sheet's today, at its due as it stood at the end of that day
     *  (refused, 409, when the date is after today or the claim was not on the sheet then). */
    @PostMapping("/claims/{id}/settle")
    public ClaimView settle(@PathVariable @Pattern(regexp = ID) String sheet, @PathVariable long id,
                            @Valid @RequestBody(required = false) SettleForm body, HttpSession session) {
        String user = CurrentUser.require(session);
        LocalDate on = body == null ? null : body.onValue();
        if (on == null) return view(service.changeStatus(sheet, user, id, ClaimStatus.SETTLED));
        SettleAsOf.Figure figure = settleAsOf.dueAt(sheet, id, on);
        return view(service.settleAsOf(sheet, user, id, on, figure.due()));
    }

    /** A steward re-settles a SETTLED claim at its figure today. */
    @PostMapping("/claims/{id}/resettle")
    public ClaimView resettle(@PathVariable @Pattern(regexp = ID) String sheet, @PathVariable long id, HttpSession session) {
        return view(service.resettle(sheet, CurrentUser.require(session), id));
    }

    /** A steward's rejection of a PENDING claim: the reason it is sent back. */
    public record RejectForm(@NotBlank @Size(max = 500) String reason) {}

    /** A steward approves a PENDING claim: it is SETTLED. */
    @PostMapping("/claims/{id}/approve")
    public ClaimView approve(@PathVariable @Pattern(regexp = ID) String sheet, @PathVariable long id, HttpSession session) {
        return view(service.approve(sheet, CurrentUser.require(session), id));
    }

    /** A steward reviews a REVIEW claim: it is OPEN. */
    @PostMapping("/claims/{id}/review")
    public ClaimView review(@PathVariable @Pattern(regexp = ID) String sheet, @PathVariable long id, HttpSession session) {
        return view(service.review(sheet, CurrentUser.require(session), id));
    }

    /** The user name a REVIEW claim's review is assigned to. */
    public record AssignReviewForm(@NotBlank @Size(max = 200) String user) {}

    /** A steward assigns a REVIEW claim's review to a user. */
    @PostMapping("/claims/{id}/assign-review")
    public ClaimView assignReview(@PathVariable @Pattern(regexp = ID) String sheet, @PathVariable long id,
                                  @Valid @RequestBody AssignReviewForm body, HttpSession session) {
        return view(service.assignReview(sheet, CurrentUser.require(session), id, body.user()));
    }

    /** A steward rejects a PENDING claim with a reason: it is OPEN again. */
    @PostMapping("/claims/{id}/reject")
    public ClaimView reject(@PathVariable @Pattern(regexp = ID) String sheet, @PathVariable long id,
                            @Valid @RequestBody RejectForm body, HttpSession session) {
        return view(service.reject(sheet, CurrentUser.require(session), id, body.reason()));
    }

    /** The date a claim is deferred until (YYYY-MM-DD). */
    public record DeferForm(@NotBlank @Pattern(regexp = "\\s*\\d{4}-\\d{2}-\\d{2}\\s*") String until) {
        LocalDate untilValue() {
            try {
                return LocalDate.parse(until.trim());
            } catch (java.time.format.DateTimeParseException e) {
                throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST, "not a date");
            }
        }
    }

    /** Defer an OPEN claim until a date after the sheet's today. */
    @PostMapping("/claims/{id}/defer")
    public ClaimView defer(@PathVariable @Pattern(regexp = ID) String sheet, @PathVariable long id,
                           @Valid @RequestBody DeferForm body, HttpSession session) {
        return view(service.defer(sheet, CurrentUser.require(session), id, body.untilValue()));
    }

    /** Hold an OPEN or PENDING claim, or release a held one. */
    @PostMapping("/claims/{id}/hold")
    public ClaimView hold(@PathVariable @Pattern(regexp = ID) String sheet, @PathVariable long id, HttpSession session) {
        return view(service.toggleHold(sheet, CurrentUser.require(session), id));
    }

    /** A steward waives an OPEN or PENDING claim's late charge. */
    @PostMapping("/claims/{id}/waive")
    public ClaimView waive(@PathVariable @Pattern(regexp = ID) String sheet, @PathVariable long id, HttpSession session) {
        return view(service.waive(sheet, CurrentUser.require(session), id));
    }

    /** A share of a claim: the person it is shared with and their percent of its due (two decimals). */
    public record ShareForm(@NotNull Long personId,
                            @NotNull @Pattern(regexp = "\\s*\\d{1,3}(\\.\\d{1,2})?\\s*") String share) {
        BigDecimal shareValue() { return new BigDecimal(share.trim()); }
    }

    /** Share a DRAFT, OPEN, PENDING or REVIEW claim with another person on the sheet. */
    @PostMapping("/claims/{id}/share")
    public ClaimView share(@PathVariable @Pattern(regexp = ID) String sheet, @PathVariable long id,
                           @Valid @RequestBody ShareForm body, HttpSession session) {
        return view(service.share(sheet, CurrentUser.require(session), id, body.personId(), body.shareValue()));
    }

    /** Remind an OPEN or PENDING claim, once per sheet-today. */
    @PostMapping("/claims/{id}/remind")
    public ClaimView remind(@PathVariable @Pattern(regexp = ID) String sheet, @PathVariable long id, HttpSession session) {
        return view(service.remind(sheet, CurrentUser.require(session), id));
    }

    /** The new date a claim is re-dated to (YYYY-MM-DD). */
    public record RedateForm(@NotBlank @Pattern(regexp = "\\s*\\d{4}-\\d{2}-\\d{2}\\s*") String date) {
        LocalDate dateValue() {
            try {
                return LocalDate.parse(date.trim());
            } catch (java.time.format.DateTimeParseException e) {
                throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST, "not a date");
            }
        }
    }

    public record BulkRedateForm(@NotNull @Size(max = 10000) List<@NotNull Long> ids,
                                 @NotBlank @Pattern(regexp = "\\s*\\d{4}-\\d{2}-\\d{2}\\s*") String date) {
        LocalDate dateValue() {
            return new RedateForm(date).dateValue();
        }
    }

    /** Re-date the selected claims together, in list order, each by the rules of re-dating one claim; each that
     *  cannot be re-dated is left as it is. */
    @PostMapping("/claims/bulk-redate")
    public BulkRedateService.Result bulkRedate(@PathVariable @Pattern(regexp = ID) String sheet,
                                               @Valid @RequestBody BulkRedateForm body, HttpSession session) {
        return bulkRedate.redate(sheet, CurrentUser.require(session), body.ids(), body.dateValue());
    }

    /** A steward re-dates an OPEN or PENDING claim. */
    @PostMapping("/claims/{id}/redate")
    public ClaimView redate(@PathVariable @Pattern(regexp = ID) String sheet, @PathVariable long id,
                            @Valid @RequestBody RedateForm body, HttpSession session) {
        return view(service.redate(sheet, CurrentUser.require(session), id, body.dateValue()));
    }

    /** A steward sets a DRAFT, OPEN or PENDING claim's due-by directly (YYYY-MM-DD). */
    @PostMapping("/claims/{id}/due-by")
    public ClaimView setDueBy(@PathVariable @Pattern(regexp = ID) String sheet, @PathVariable long id,
                              @Valid @RequestBody RedateForm body, HttpSession session) {
        return view(service.setDueBy(sheet, CurrentUser.require(session), id, body.dateValue()));
    }

    /** A proof's kind: receipt or photo (blank or absent: none chosen, a receipt). */
    public record ProofForm(@Size(max = 40) String kind) {}

    /** Add a proof of a kind to a DRAFT, OPEN or PENDING claim: its proofs count goes up by one. */
    @PostMapping("/claims/{id}/proof")
    public ClaimView addProof(@PathVariable @Pattern(regexp = ID) String sheet, @PathVariable long id,
                              @Valid @RequestBody(required = false) ProofForm body, HttpSession session) {
        String raw = body == null || body.kind() == null ? "" : body.kind().trim();
        ProofKind kind = raw.isEmpty() ? null : ProofKind.of(raw)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "a proof's kind is receipt or photo"));
        return view(service.addProof(sheet, CurrentUser.require(session), id, kind));
    }

    /** A comment's text: not blank once trimmed. */
    public record CommentForm(@NotBlank @Size(max = 1000) String text) {}

    /** Comment on a claim, whatever its status. */
    @PostMapping("/claims/{id}/comment")
    public ClaimView comment(@PathVariable @Pattern(regexp = ID) String sheet, @PathVariable long id,
                             @Valid @RequestBody CommentForm body, HttpSession session) {
        return view(service.comment(sheet, CurrentUser.require(session), id, body.text()));
    }

    /** A claim line: a label (not blank once trimmed), a quantity (a whole number, at least 1) and a unit amount (up
     *  to two decimals). */
    public record LineForm(@NotBlank @Size(max = 200) String label,
                           @NotNull @Pattern(regexp = "\\s*\\d{1,6}\\s*") String qty,
                           @NotNull @Pattern(regexp = "\\s*\\d{1,10}(\\.\\d{1,2})?\\s*") String unit) {
        int qtyValue() { return Integer.parseInt(qty.trim()); }
        BigDecimal unitValue() { return new BigDecimal(unit.trim()); }
    }

    /** Add a line to a DRAFT claim: its amount becomes its lines' total. */
    @PostMapping("/claims/{id}/line")
    public ClaimView addLine(@PathVariable @Pattern(regexp = ID) String sheet, @PathVariable long id,
                             @Valid @RequestBody LineForm body, HttpSession session) {
        return view(service.addLine(sheet, CurrentUser.require(session), id, body.label(), body.qtyValue(), body.unitValue()));
    }

    /** The person a claim is moved to. */
    public record ReassignForm(@NotNull Long personId) {}

    /** A steward moves a DRAFT, OPEN or PENDING claim to another person on the sheet. */
    @PostMapping("/claims/{id}/reassign")
    public ClaimView reassign(@PathVariable @Pattern(regexp = ID) String sheet, @PathVariable long id,
                              @Valid @RequestBody ReassignForm body, HttpSession session) {
        return view(service.reassign(sheet, CurrentUser.require(session), id, body.personId()));
    }

    /** The amount split off a claim: more than 0.00 and less than the claim's amount, up to two decimals. */
    public record SplitForm(@NotNull @Pattern(regexp = "\\s*\\d{1,10}(\\.\\d{1,2})?\\s*") String amount) {
        BigDecimal amountValue() { return new BigDecimal(amount.trim()); }
    }

    /** Split an amount off an OPEN claim into a new OPEN claim; the new claim is returned. */
    @PostMapping("/claims/{id}/split")
    public ClaimView split(@PathVariable @Pattern(regexp = ID) String sheet, @PathVariable long id,
                           @Valid @RequestBody SplitForm body, HttpSession session) {
        return view(service.split(sheet, CurrentUser.require(session), id, body.amountValue()));
    }

    /** Settle part of an OPEN claim: the amount is split off and the new claim settled at once; the new claim is returned. */
    @PostMapping("/claims/{id}/settle-part")
    public ClaimView settlePart(@PathVariable @Pattern(regexp = ID) String sheet, @PathVariable long id,
                                @Valid @RequestBody SplitForm body, HttpSession session) {
        return view(service.partSettle(sheet, CurrentUser.require(session), id, body.amountValue()));
    }

    /** A void's reason, chosen from the sheet's void reasons (blank or absent: none). */
    public record VoidForm(@Size(max = 200) String reason) {}

    /** Void a DRAFT, OPEN or PENDING claim; while the sheet has void reasons, with one of them. */
    @PostMapping("/claims/{id}/void")
    public ClaimView voidClaim(@PathVariable @Pattern(regexp = ID) String sheet, @PathVariable long id,
                               @Valid @RequestBody(required = false) VoidForm body, HttpSession session) {
        return view(service.voidClaim(sheet, CurrentUser.require(session), id, body == null ? null : body.reason()));
    }

    /** The claims selected to void together, and the one reason chosen (blank or absent: none). */
    public record BulkVoidForm(@NotNull @Size(max = 10000) List<@NotNull Long> ids, @Size(max = 200) String reason) {}

    /** Void the selected claims together, in list order, each exactly as the row's void; each that cannot be voided
     *  is left as it is. */
    @PostMapping("/claims/bulk-void")
    public BulkVoidService.Result bulkVoid(@PathVariable @Pattern(regexp = ID) String sheet,
                                           @Valid @RequestBody BulkVoidForm body, HttpSession session) {
        return bulkVoid.voidAll(sheet, CurrentUser.require(session), body.ids(), body.reason());
    }
}
