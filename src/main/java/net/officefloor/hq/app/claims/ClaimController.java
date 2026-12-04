package net.officefloor.hq.app.claims;

import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import java.util.List;
import net.officefloor.hq.app.pools.PoolService;
import net.officefloor.hq.app.session.CurrentUser;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** List the sheet's claims, add one to a person, edit one, and change its status. Signed-in only. */
@RestController
@RequestMapping("/api/sheets/{sheetId}")
public class ClaimController {

    private final ClaimService claims;
    private final BulkClaimService bulk;
    private final CurrentUser currentUser;
    private final SettleAsOf settleAsOf;
    private final GradeDueTotals gradeDues;
    private final PoolService pools;

    public ClaimController(ClaimService claims, BulkClaimService bulk, CurrentUser currentUser,
            SettleAsOf settleAsOf, GradeDueTotals gradeDues, PoolService pools) {
        this.pools = pools;
        this.gradeDues = gradeDues;
        this.settleAsOf = settleAsOf;
        this.claims = claims;
        this.bulk = bulk;
        this.currentUser = currentUser;
    }

    @GetMapping("/claims")
    public List<ClaimView> list(@PathVariable String sheetId, HttpSession session) {
        currentUser.require(session);
        return claims.views(sheetId);
    }

    /** The sheet's claimed-total, due-total and overdue-total, as its screen shows them. */
    @GetMapping("/totals")
    public SheetTotals totals(@PathVariable String sheetId, HttpSession session) {
        currentUser.require(session);
        return claims.totals(sheetId, pools.cutTotals(sheetId));
    }

    /** Whether the sheet exists and, if so, per grade with anyone on it, its summary due-total; a sheet never loaded is not made. */
    @GetMapping("/grade-due-totals")
    public GradeDueTotalsView gradeDueTotals(@PathVariable String sheetId, HttpSession session) {
        currentUser.require(session);
        java.util.Map<String, String> grades = gradeDues.of(sheetId);
        return new GradeDueTotalsView(grades != null, grades == null ? java.util.Map.of() : grades);
    }

    /** Every tag ever used on the sheet's claims, sorted. */
    @GetMapping("/tags")
    public List<String> tags(@PathVariable String sheetId, HttpSession session) {
        currentUser.require(session);
        return claims.tagsEverUsed(sheetId);
    }

    @PostMapping("/people/{personId}/claims")
    public ClaimView add(@PathVariable String sheetId, @PathVariable long personId,
            @Valid @RequestBody ClaimRequest request, HttpSession session) {
        String user = currentUser.require(session);
        return claims.view(claims.add(sheetId, user, personId, request));
    }

    @PutMapping("/claims/{claimId}")
    public ClaimView update(@PathVariable String sheetId, @PathVariable long claimId,
            @Valid @RequestBody ClaimRequest request, HttpSession session) {
        String user = currentUser.require(session);
        return claims.view(claims.update(sheetId, user, claimId, request));
    }

    /** Change a draft claim's amount from its row, under the claim form's rules. */
    @PutMapping("/claims/{claimId}/amount")
    public ClaimView updateAmount(@PathVariable String sheetId, @PathVariable long claimId,
            @Valid @RequestBody AmountRequest request, HttpSession session) {
        String user = currentUser.require(session);
        return claims.view(claims.updateAmount(sheetId, user, claimId, request.amount()));
    }

    /**
     * Open the claim's editor: locks it for everyone else until it is saved or cancelled, or the
     * sheet's today changes. A claim that cannot be edited (not a draft, or dated inside a closed
     * period) refused (409); one locked by another user is refused (423).
     */
    @PostMapping("/claims/{claimId}/lock")
    public ClaimView lock(@PathVariable String sheetId, @PathVariable long claimId, HttpSession session) {
        String user = currentUser.require(session);
        return claims.view(claims.lock(sheetId, user, claimId));
    }

    /** Cancel the claim's editor: releases the user's own lock on it (another user's is left). */
    @PostMapping("/claims/{claimId}/unlock")
    public ClaimView unlock(@PathVariable String sheetId, @PathVariable long claimId, HttpSession session) {
        String user = currentUser.require(session);
        return claims.view(claims.unlock(sheetId, user, claimId));
    }

    /** Move a claim to another status: open, settle or void; a change not allowed is refused (409). */
    @PostMapping("/claims/{claimId}/{action:open|settle|void}")
    public ClaimView changeStatus(@PathVariable String sheetId, @PathVariable long claimId,
            @PathVariable String action, @RequestBody(required = false) StatusRequest request,
            HttpSession session) {
        String user = currentUser.require(session);
        if (action.equals("settle") && request != null && request.on() != null && !request.on().isBlank()) {
            // settled as of a date: the due frozen is the claim's due at the end of that day
            SettleAsOf.Then then = settleAsOf.dueOn(sheetId, claimId, request.on());
            return claims.view(claims.settleAsOf(sheetId, user, claimId, then.on(), then.due()));
        }
        ClaimStatus next = switch (action) {
            case "open" -> ClaimStatus.OPEN;
            case "settle" -> ClaimStatus.SETTLED;
            default -> ClaimStatus.VOID;
        };
        return claims.view(claims.changeStatus(sheetId, user, claimId, next,
                request == null ? null : request.reason()));
    }

    /** Delete a DRAFT claim (it becomes DELETED); any other status, or a closed period, is refused (409). */
    @PostMapping("/claims/{claimId}/delete")
    public ClaimView delete(@PathVariable String sheetId, @PathVariable long claimId, HttpSession session) {
        String user = currentUser.require(session);
        return claims.view(claims.delete(sheetId, user, claimId));
    }

    /** Restore a DELETED claim to DRAFT on the sheet-today it was deleted; otherwise refused (409). */
    @PostMapping("/claims/{claimId}/restore")
    public ClaimView restore(@PathVariable String sheetId, @PathVariable long claimId, HttpSession session) {
        String user = currentUser.require(session);
        return claims.view(claims.restore(sheetId, user, claimId));
    }

    /** Defer an OPEN claim until a date after the sheet's today; anything else is refused (400/409). */
    @PostMapping("/claims/{claimId}/defer")
    public ClaimView defer(@PathVariable String sheetId, @PathVariable long claimId,
            @RequestBody DeferRequest request, HttpSession session) {
        String user = currentUser.require(session);
        return claims.view(claims.defer(sheetId, user, claimId, request.until()));
    }

    /** Remind an OPEN or PENDING claim, once per sheet-today; anything else is refused (409). */
    @PostMapping("/claims/{claimId}/remind")
    public ClaimView remind(@PathVariable String sheetId, @PathVariable long claimId, HttpSession session) {
        String user = currentUser.require(session);
        return claims.view(claims.remind(sheetId, user, claimId));
    }

    /** Hold an OPEN or PENDING claim, or release it when held; anything else is refused (409). */
    @PostMapping("/claims/{claimId}/hold")
    public ClaimView hold(@PathVariable String sheetId, @PathVariable long claimId, HttpSession session) {
        String user = currentUser.require(session);
        return claims.view(claims.toggleHold(sheetId, user, claimId));
    }

    /** A steward waives an OPEN or PENDING claim's late charge, once; anything else is refused (403/409). */
    @PostMapping("/claims/{claimId}/waive")
    public ClaimView waive(@PathVariable String sheetId, @PathVariable long claimId, HttpSession session) {
        String user = currentUser.require(session);
        return claims.view(claims.waive(sheetId, user, claimId));
    }

    /** Share a claim with another person; refused (400 bad share, 409 not shareable). */
    @PostMapping("/claims/{claimId}/shares")
    public ClaimView share(@PathVariable String sheetId, @PathVariable long claimId,
            @RequestBody ShareRequest request, HttpSession session) {
        String user = currentUser.require(session);
        return claims.view(claims.share(sheetId, user, claimId, request));
    }

    /** Comment on a claim; a blank comment is refused (400). */
    @PostMapping("/claims/{claimId}/comments")
    public ClaimView comment(@PathVariable String sheetId, @PathVariable long claimId,
            @RequestBody CommentRequest request, HttpSession session) {
        String user = currentUser.require(session);
        return claims.view(claims.comment(sheetId, user, claimId, request.text()));
    }

    /** Add a line to a DRAFT claim; refused otherwise (400 bad line, 409 not editable, 423 locked). */
    @PostMapping("/claims/{claimId}/lines")
    public ClaimView addLine(@PathVariable String sheetId, @PathVariable long claimId,
            @RequestBody LineRequest request, HttpSession session) {
        String user = currentUser.require(session);
        return claims.view(claims.addLine(sheetId, user, claimId, request));
    }

    /** Split an amount off an OPEN claim into a new OPEN claim of the same person; refused otherwise. */
    @PostMapping("/claims/{claimId}/split")
    public ClaimView split(@PathVariable String sheetId, @PathVariable long claimId,
            @RequestBody SplitRequest request, HttpSession session) {
        String user = currentUser.require(session);
        return claims.view(claims.split(sheetId, user, claimId, request.amount()));
    }

    /** Part-settle an OPEN claim: split the amount off and settle the new claim at once; refused whole otherwise. */
    @PostMapping("/claims/{claimId}/settle-part")
    public ClaimView settlePart(@PathVariable String sheetId, @PathVariable long claimId,
            @RequestBody SplitRequest request, HttpSession session) {
        String user = currentUser.require(session);
        return claims.view(claims.settlePart(sheetId, user, claimId, request.amount()));
    }

    /**
     * Raise the claim's proofs count by one, a proof of the kind given (receipt or photo; none: a
     * receipt); any other kind is refused (400); a SETTLED or VOID claim, or one in a closed period, is refused (409).
     */
    @PostMapping("/claims/{claimId}/proof")
    public ClaimView addProof(@PathVariable String sheetId, @PathVariable long claimId,
            @Valid @RequestBody(required = false) ProofRequest request, HttpSession session) {
        String user = currentUser.require(session);
        String kind = request == null || request.kind() == null || request.kind().isBlank() ? null : request.kind().strip();
        return claims.view(claims.addProof(sheetId, user, claimId, kind));
    }

    /** A steward moves a DRAFT, OPEN or PENDING claim to another person on the sheet. */
    @PostMapping("/claims/{claimId}/reassign")
    public ClaimView reassign(@PathVariable String sheetId, @PathVariable long claimId,
            @Valid @RequestBody ReassignRequest request, HttpSession session) {
        String user = currentUser.require(session);
        return claims.view(claims.reassign(sheetId, user, claimId, request.personId()));
    }

    /** A steward re-dates an OPEN or PENDING claim; refused otherwise (400/403/409/422). */
    @PostMapping("/claims/{claimId}/redate")
    public ClaimView redate(@PathVariable String sheetId, @PathVariable long claimId,
            @RequestBody RedateRequest request, HttpSession session) {
        String user = currentUser.require(session);
        return claims.view(claims.redate(sheetId, user, claimId, request.date()));
    }

    /** A steward sets a DRAFT, OPEN or PENDING claim's due-by directly; refused otherwise (400/403/409). */
    @PostMapping("/claims/{claimId}/due-by")
    public ClaimView setDueBy(@PathVariable String sheetId, @PathVariable long claimId,
            @RequestBody DueByRequest request, HttpSession session) {
        String user = currentUser.require(session);
        return claims.view(claims.setDueBy(sheetId, user, claimId, request.date()));
    }

    /** A steward assigns a REVIEW claim's review to a user; refused otherwise (400/403/409). */
    @PostMapping("/claims/{claimId}/assign-review")
    public ClaimView assignReview(@PathVariable String sheetId, @PathVariable long claimId,
            @RequestBody AssignReviewRequest request, HttpSession session) {
        String user = currentUser.require(session);
        return claims.view(claims.assignReview(sheetId, user, claimId, request.user()));
    }

    /** A steward reviews a REVIEW claim (it becomes OPEN, numbered now); refused otherwise (403/409). */
    @PostMapping("/claims/{claimId}/review")
    public ClaimView review(@PathVariable String sheetId, @PathVariable long claimId, HttpSession session) {
        String user = currentUser.require(session);
        return claims.view(claims.review(sheetId, user, claimId));
    }

    /** A steward approves a PENDING claim (it becomes SETTLED). */
    @PostMapping("/claims/{claimId}/approve")
    public ClaimView approve(@PathVariable String sheetId, @PathVariable long claimId, HttpSession session) {
        String user = currentUser.require(session);
        return claims.view(claims.approve(sheetId, user, claimId));
    }

    /** A steward re-settles a SETTLED claim at the figure it would have today as an unbound open claim. */
    @PostMapping("/claims/{claimId}/resettle")
    public ClaimView resettle(@PathVariable String sheetId, @PathVariable long claimId, HttpSession session) {
        String user = currentUser.require(session);
        return claims.view(claims.resettle(sheetId, user, claimId));
    }

    /** A steward rejects a PENDING claim with a reason (it is OPEN again). */
    @PostMapping("/claims/{claimId}/reject")
    public ClaimView reject(@PathVariable String sheetId, @PathVariable long claimId,
            @RequestBody RejectRequest request, HttpSession session) {
        String user = currentUser.require(session);
        return claims.view(claims.reject(sheetId, user, claimId, request.reason()));
    }

    /** Open the selected claims, in list order; each that cannot be opened is refused and left as it is. */
    @PostMapping("/claims/bulk-open")
    public BulkOpenResult bulkOpen(@PathVariable String sheetId, @Valid @RequestBody BulkOpenRequest request,
            HttpSession session) {
        String user = currentUser.require(session);
        return bulk.open(sheetId, user, request.claimIds());
    }

    /** Settle the selected claims, in list order; each that cannot be settled is refused and left as it is. */
    @PostMapping("/claims/bulk-settle")
    public BulkSettleResult bulkSettle(@PathVariable String sheetId, @Valid @RequestBody BulkOpenRequest request,
            HttpSession session) {
        String user = currentUser.require(session);
        return bulk.settle(sheetId, user, request.claimIds());
    }

    /** Move the selected claims to another person, in list order; each that cannot be moved is refused and left as it is. */
    @PostMapping("/claims/bulk-reassign")
    public BulkReassignResult bulkReassign(@PathVariable String sheetId,
            @Valid @RequestBody BulkReassignRequest request, HttpSession session) {
        String user = currentUser.require(session);
        return bulk.reassign(sheetId, user, request.claimIds(), request.personId());
    }

    /** Re-date the selected claims, in list order; each that cannot be re-dated is refused and left as it is. */
    @PostMapping("/claims/bulk-redate")
    public BulkRedateResult bulkRedate(@PathVariable String sheetId,
            @Valid @RequestBody BulkRedateRequest request, HttpSession session) {
        String user = currentUser.require(session);
        return bulk.redate(sheetId, user, request.claimIds(), request.date());
    }

    /** Void the selected claims, in list order; each that cannot be voided is refused and left as it is. */
    @PostMapping("/claims/bulk-void")
    public BulkVoidResult bulkVoid(@PathVariable String sheetId,
            @Valid @RequestBody BulkVoidRequest request, HttpSession session) {
        String user = currentUser.require(session);
        return bulk.voidAll(sheetId, user, request.claimIds(), request.reason());
    }
}
