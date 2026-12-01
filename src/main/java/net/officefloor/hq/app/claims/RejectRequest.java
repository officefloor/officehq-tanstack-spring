package net.officefloor.hq.app.claims;

/** Why a steward rejects a PENDING claim. */
public record RejectRequest(String reason) {
}
