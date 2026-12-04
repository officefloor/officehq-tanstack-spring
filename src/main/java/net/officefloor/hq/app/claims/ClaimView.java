package net.officefloor.hq.app.claims;

import java.time.LocalDate;
import java.util.List;

/**
 * A claim as the screen sees it; the amount always with two decimals; number null when none;
 * settledDue the due fixed when it was settled (two decimals), null when not settled or n/a;
 * openedBy the user who opened it, null when never opened; stated whether the person's last
 * statement bound it, statedDue the figure it was bound to (null when unbound or n/a); corrects
 * the number of the settled claim a correction corrects, null for any other claim; dueBy the
 * due-by (yyyy-MM-dd) fixed when the claim was created; log its status log, oldest first, one line
 * per status it has had: &lt;STATUS&gt; by &lt;user&gt; on &lt;date&gt; due=&lt;due&gt;; deferred whether it is
 * deferred on the sheet's today, deferredUntil the date it was last deferred until (null when never deferred);
 * proofs its proofs count; statuses its status log as data, oldest first: each status it took and
 * the sheet's today (yyyy-MM-dd) when it did; splitFrom the number of the claim it was split off, null
 * for any other claim; lockedBy the user whose open editor locks the claim, null when unlocked;
 * lateEntry whether it was added while its period was soft-closed; reminded the last sheet-today
 * (yyyy-MM-dd) a reminder was written for it, null when never reminded; ref its external reference,
 * null when none; tags its tags, sorted (empty when none); voidReason the reason it was voided
 * with, null when none; comments its comments, oldest first: &lt;user&gt; on &lt;date&gt;: &lt;text&gt;; settleBatch
 * the bulk settle batch that settled it (or made it PENDING), null when none; lines its lines, in the
 * order added: &lt;label&gt; &lt;qty&gt; x &lt;unit&gt;; waived whether a steward waived its late charge;
 * receiptProofs and photoProofs how many of its proofs are of each kind; held whether the claim is held;
 * shares the people holding a share of it, in the order added, each with its percent (two decimals);
 * reviewAssignee the user a steward assigned its review to, null when never assigned.
 */
public record ClaimView(long id, long personId, String amount, String date, String note, String status,
        String number, String settledDue, String openedBy, boolean stated, String statedDue,
        String corrects, String dueBy, List<String> log, boolean deferred, String deferredUntil, int proofs,
        List<StatusChange> statuses, String splitFrom, String lockedBy,
        boolean lateEntry, String reminded, String ref, List<String> tags,
        String voidReason, List<String> comments, Long settleBatch, List<String> lines,
        boolean waived, int receiptProofs, int photoProofs, boolean held, List<ShareView> shares,
        String reviewAssignee) {

    /** A share of the claim: the person holding it and their percent (two decimals). */
    public record ShareView(long personId, String share) {
    }

    /** One status a claim took, and the sheet's today (yyyy-MM-dd) when it did. */
    public record StatusChange(String status, String on) {
    }

    public static ClaimView of(Claim claim, List<ClaimLogEntry> log, List<ClaimComment> comments, List<ClaimLine> lines,
            LocalDate today) {
        // a claim voided while deferred still shows as deferred until that date (a VOID claim counts
        // in no total, so this changes no figure)
        boolean deferred = claim.isDeferredOn(today)
                || (claim.getStatus() == ClaimStatus.VOID && claim.getDeferredUntil() != null && today != null
                        && today.isBefore(claim.getDeferredUntil()));
        return new ClaimView(claim.getId(), claim.getPersonId(), claim.getAmount().toPlainString(),
                claim.getDate().toString(), claim.getNote(),
                claim.getStatus().name(), claim.getNumber(),
                claim.getSettledDue() == null ? null : claim.getSettledDue().toPlainString(),
                claim.getOpenedBy(), claim.isStated(),
                claim.getStatedDue() == null ? null : claim.getStatedDue().toPlainString(),
                claim.getCorrects(), claim.getDueBy().toString(), log.stream().map(ClaimLogEntry::line).toList(),
                deferred, claim.getDeferredUntil() == null ? null : claim.getDeferredUntil().toString(), claim.getProofs(),
                log.stream().map(e -> new StatusChange(e.getStatus().name(), e.getOn().toString())).toList(),
                claim.getSplitFrom(), claim.lockHolderOn(today), claim.isLateEntry(),
                claim.getRemindedOn() == null ? null : claim.getRemindedOn().toString(), claim.getRef(),
                claim.getTags(), claim.getVoidReason(), comments.stream().map(ClaimComment::line).toList(),
                claim.getSettleBatch(), lines.stream().map(ClaimLine::line).toList(), claim.isWaived(),
                claim.getReceiptProofs(), claim.getPhotoProofs(), claim.isHeld(),
                claim.getShares().stream()
                        .map(s -> new ShareView(s.personId(), s.share().setScale(2).toPlainString())).toList(),
                claim.getReviewAssignee());
    }
}
