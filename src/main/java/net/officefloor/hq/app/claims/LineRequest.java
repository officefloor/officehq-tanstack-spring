package net.officefloor.hq.app.claims;

/** A claim line: a label (not blank), a whole quantity of at least 1 and a unit amount with up to two decimals. */
public record LineRequest(String label, String qty, String unit) {
}
