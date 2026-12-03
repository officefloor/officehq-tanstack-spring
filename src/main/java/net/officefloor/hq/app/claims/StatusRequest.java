package net.officefloor.hq.app.claims;

/**
 * The body of a status change: the reason a claim is voided with (chosen from the sheet's list;
 * null or blank when none), and the date (yyyy-MM-dd) a settle is taken as of (null or blank: the
 * sheet's today).
 */
public record StatusRequest(String reason, String on) {
}
