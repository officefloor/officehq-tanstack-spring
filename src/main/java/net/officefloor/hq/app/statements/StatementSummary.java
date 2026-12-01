package net.officefloor.hq.app.statements;

/**
 * A person's statements as the screen sees them: how many were taken, and the last one's
 * due-total (two decimals; null when it was n/a) and date (yyyy-MM-dd).
 */
public record StatementSummary(long personId, long count, String dueTotal, String date) {
}
