package net.officefloor.hq.app.claims;

/** A sheet's rollup totals, each with two decimals: claimed-total, due-total and overdue-total. */
public record SheetTotals(String claimedTotal, String dueTotal, String overdueTotal) {
}
