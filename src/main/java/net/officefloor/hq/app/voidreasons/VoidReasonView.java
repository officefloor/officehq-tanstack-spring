package net.officefloor.hq.app.voidreasons;

/** A void reason as the screen sees it. */
public record VoidReasonView(String reason) {

    static VoidReasonView of(VoidReason reason) {
        return new VoidReasonView(reason.getReason());
    }
}
