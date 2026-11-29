package net.officefloor.hq.app.claims;

import java.math.RoundingMode;
import net.officefloor.hq.app.audit.SheetChange;

/**
 * A claim added to, edited on, or changing status on a sheet: the person's name, the amount as shown
 * (two decimals), the date, and — when the claim has one — its number; a settled claim also carries the
 * due it was settled at, a rejected one the reason ({@code tail}: the closing field, written as is).
 */
public record ClaimChanged(String event, String sheetId, String user, String person, String amount, String date,
                           String number, String tail)
        implements SheetChange {

    /** A claim added: its line ends with {@code ref=<reference>} when it was given one, then
     *  {@code tags=<comma separated, sorted>} when it was given any. */
    static ClaimChanged added(String user, String person, Claim c) {
        ClaimChanged change = of("CLAIM_ADDED", user, person, c, c.getNumber());
        java.util.List<String> tail = new java.util.ArrayList<>();
        if (c.getRef() != null) tail.add("ref=" + c.getRef());
        if (!c.getTags().isEmpty()) tail.add("tags=" + String.join(",", c.getTags()));
        if (tail.isEmpty()) return change;
        return new ClaimChanged(change.event(), change.sheetId(), user, person, change.amount(), change.date(),
                change.number(), String.join(" ", tail));
    }

    /** A claim added while its period is soft-closed: named like its CLAIM_ADDED line. */
    static ClaimChanged lateEntry(String user, String person, Claim c) {
        return of("LATE_ENTRY", user, person, c, c.getNumber());
    }

    static ClaimChanged edited(String user, String person, Claim c) {
        return of("CLAIM_EDITED", user, person, c, c.getNumber());
    }

    /**
     * A claim moved to {@code status}: CLAIM_OPENED, CLAIM_SETTLED, CLAIM_VOIDED, CLAIM_DELETED or
     * CLAIM_RESTORED (a deleted claim a DRAFT again), carrying
     * the claim's number (a voided claim keeps the number it had).
     */
    static ClaimChanged statusChanged(String user, String person, Claim c) {
        String number = c.getNumber();
        String event = switch (c.getStatus()) {
            case OPEN -> "CLAIM_OPENED";
            case PENDING -> "CLAIM_PENDING";
            case SETTLED -> "CLAIM_SETTLED";
            case VOID -> "CLAIM_VOIDED";
            case DELETED -> "CLAIM_DELETED";
            case DRAFT -> "CLAIM_RESTORED";
            case REVIEW -> "CLAIM_REVIEW";
        };
        ClaimChanged change = of(event, user, person, c, number);
        if (c.getStatus() == ClaimStatus.VOID && c.getVoidReason() != null) {
            return new ClaimChanged(change.event(), change.sheetId(), user, person, change.amount(), change.date(),
                    number, "reason=" + c.getVoidReason());
        }
        if (c.getStatus() != ClaimStatus.SETTLED) return change;
        // a settled claim's line ends with the due it was settled at; n/a when its grade had no rate
        return new ClaimChanged(change.event(), change.sheetId(), user, person, change.amount(), change.date(), number,
                "due=" + settledDueOf(c));
    }

    /** A SETTLED claim a steward voided: its line ends with the frozen figure it reversed (n/a when none), then
     *  reason=<the void reason> when one was given. */
    static ClaimChanged voidedSettled(String user, String person, Claim c) {
        return new ClaimChanged("CLAIM_VOIDED", c.getSheetId(), user, person, amountOf(c), c.getDate().toString(),
                c.getNumber(), "reversed=" + settledDueOf(c)
                + (c.getVoidReason() == null ? "" : " reason=" + c.getVoidReason()));
    }

    /** An OPEN claim deferred: its line ends with the date it is deferred until. */
    static ClaimChanged deferred(String user, String person, Claim c) {
        return new ClaimChanged("CLAIM_DEFERRED", c.getSheetId(), user, person, amountOf(c), c.getDate().toString(),
                c.getNumber(), "until=" + c.getDeferredUntil());
    }

    /** An OPEN or PENDING claim reminded: named like every claim line. */
    static ClaimChanged reminded(String user, String person, Claim c) {
        return of("REMIND", user, person, c, c.getNumber());
    }

    /** An OPEN or PENDING claim's late charge waived by a steward: named like every claim line. */
    static ClaimChanged waived(String user, String person, Claim c) {
        return of("CLAIM_WAIVED", user, person, c, c.getNumber());
    }

    /** A claim shared with another person: named like every claim line, its line ends with the holder's name and
     *  their share. */
    static ClaimChanged shared(String user, String person, Claim c, String with, java.math.BigDecimal share) {
        return new ClaimChanged("CLAIM_SHARED", c.getSheetId(), user, person, amountOf(c), c.getDate().toString(),
                c.getNumber(), "with=" + with + " share=" + share.setScale(2, RoundingMode.UNNECESSARY).toPlainString());
    }

    /** An OPEN or PENDING claim held (CLAIM_HELD) or released (CLAIM_RELEASED): named like every claim line. */
    static ClaimChanged heldOrReleased(String user, String person, Claim c) {
        return of(c.isHeld() ? "CLAIM_HELD" : "CLAIM_RELEASED", user, person, c, c.getNumber());
    }

    /** A reminded claim escalated: named like every claim line. */
    static ClaimChanged escalated(String user, String person, Claim c) {
        return of("ESCALATE", user, person, c, c.getNumber());
    }

    /** A PENDING claim a steward approved: it is SETTLED, its line ending with the due it was settled at. */
    static ClaimChanged approved(String user, String person, Claim c) {
        return new ClaimChanged("CLAIM_APPROVED", c.getSheetId(), user, person, amountOf(c), c.getDate().toString(),
                c.getNumber(), "due=" + settledDueOf(c));
    }

    /** A PENDING claim a steward rejected, back to OPEN: its line ends with the reason given. */
    static ClaimChanged rejected(String user, String person, Claim c, String reason) {
        return new ClaimChanged("CLAIM_REJECTED", c.getSheetId(), user, person, amountOf(c), c.getDate().toString(),
                c.getNumber(), "reason=" + reason);
    }

    /** A REVIEW claim a steward reviewed: named like every claim line (no number yet); CLAIM_OPENED follows. */
    static ClaimChanged reviewed(String user, String person, Claim c) {
        return of("CLAIM_REVIEWED", user, person, c, null);
    }

    /** A REVIEW claim a steward assigned to a user: named like every claim line (no number yet), its line ends with
     *  the user it is assigned to. */
    static ClaimChanged reviewAssigned(String user, String person, Claim c) {
        return new ClaimChanged("REVIEW_ASSIGNED", c.getSheetId(), user, person, amountOf(c), c.getDate().toString(),
                c.getNumber(), "user=" + c.getReviewAssigned());
    }

    /** A claim moved to another person: named like every claim line, with its new person; its line ends with the
     *  names it moved from and to. */
    static ClaimChanged reassigned(String user, String from, String to, Claim c) {
        return new ClaimChanged("CLAIM_REASSIGNED", c.getSheetId(), user, to, amountOf(c), c.getDate().toString(),
                c.getNumber(), "from=" + from + " to=" + to);
    }

    /** An OPEN claim split: named with its remaining amount, its line ends with the number of the new claim. */
    static ClaimChanged split(String user, String person, Claim c, String into) {
        return new ClaimChanged("CLAIM_SPLIT", c.getSheetId(), user, person, amountOf(c), c.getDate().toString(),
                c.getNumber(), "into=" + (into == null ? "" : into));
    }

    /** A proof added to a claim: its line ends with the claim's proofs count now, then {@code kind=<kind>} when a
     *  kind was chosen (null: none chosen, a receipt). */
    static ClaimChanged proofAdded(String user, String person, Claim c, ProofKind chosen) {
        return new ClaimChanged("CLAIM_PROOF_ADDED", c.getSheetId(), user, person, amountOf(c), c.getDate().toString(),
                c.getNumber(), "proofs=" + c.getProofs() + (chosen == null ? "" : " kind=" + chosen.label()));
    }

    /** This line with on=<date> at its end: a claim settled as of that date. */
    ClaimChanged withOn(java.time.LocalDate on) {
        String more = "on=" + on;
        return new ClaimChanged(event, sheetId, user, person, amount, date, number,
                tail == null || tail.isBlank() ? more : tail + " " + more);
    }

    /** A SETTLED claim a steward re-settled: its line ends with the due it was settled at before and now. */
    static ClaimChanged resettled(String user, String person, Claim c, java.math.BigDecimal old) {
        return new ClaimChanged("CLAIM_RESETTLED", c.getSheetId(), user, person, amountOf(c), c.getDate().toString(),
                c.getNumber(), "old=" + dueOf(old) + " new=" + settledDueOf(c));
    }

    /** An OPEN or PENDING claim a steward re-dated: named with its new date (and number), its line ends with the
     *  dates it moved from and to. */
    static ClaimChanged redated(String user, String person, Claim c, java.time.LocalDate old) {
        return new ClaimChanged("CLAIM_REDATED", c.getSheetId(), user, person, amountOf(c), c.getDate().toString(),
                c.getNumber(), "old=" + old + " new=" + c.getDate());
    }

    /** A DRAFT, OPEN or PENDING claim whose due-by a steward set directly: its line ends with the due-by it had
     *  before and now. */
    static ClaimChanged dueBySet(String user, String person, Claim c, java.time.LocalDate old) {
        return new ClaimChanged("CLAIM_DUE_BY_SET", c.getSheetId(), user, person, amountOf(c), c.getDate().toString(),
                c.getNumber(), "old=" + old + " new=" + c.getDueBy());
    }

    /** A comment written on a claim: named like every claim line, its line ends with the comment's text. */
    static ClaimChanged commentAdded(String user, String person, Claim c, String text) {
        return new ClaimChanged("COMMENT_ADDED", c.getSheetId(), user, person, amountOf(c), c.getDate().toString(),
                c.getNumber(), "text=" + text);
    }

    /** A line added to a DRAFT claim: named with the claim's new amount, its line ends with the line's label,
     *  quantity and unit amount. */
    static ClaimChanged lineAdded(String user, String person, Claim c, ClaimLine line) {
        return new ClaimChanged("CLAIM_LINE_ADDED", c.getSheetId(), user, person, amountOf(c), c.getDate().toString(),
                c.getNumber(), "label=" + line.getLabel() + " qty=" + line.getQty() + " unit=" + line.unitShown());
    }

    private static String dueOf(java.math.BigDecimal due) {
        return due == null ? "n/a" : due.setScale(2, RoundingMode.UNNECESSARY).toPlainString();
    }

    // a settled claim's due; n/a when its grade had no rate
    private static String settledDueOf(Claim c) {
        return c.getSettledDue() == null ? "n/a" : c.getSettledDue().setScale(2, RoundingMode.UNNECESSARY).toPlainString();
    }

    private static String amountOf(Claim c) {
        return c.getAmount().setScale(2, RoundingMode.UNNECESSARY).toPlainString();
    }

    private static ClaimChanged of(String event, String user, String person, Claim c, String number) {
        return new ClaimChanged(event, c.getSheetId(), user, person,
                amountOf(c), c.getDate().toString(), number, null);
    }

    @Override
    public String fields() {
        return "person=" + person + " amount=" + amount + " date=" + date
                + (number == null ? "" : " number=" + number)
                + (tail == null ? "" : " " + tail);
    }
}
