package net.officefloor.hq.app.claims;

/** The due-by (yyyy-mm-dd) a steward sets on a DRAFT, OPEN or PENDING claim. */
public record DueByRequest(String date) {
}
