package net.officefloor.hq.app.claims;

/** The reason a claim is voided with, chosen from the sheet's list; null or blank when none. */
public record VoidRequest(String reason) {
}
