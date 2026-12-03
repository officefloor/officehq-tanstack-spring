package net.officefloor.hq.app.statements;

import java.util.List;

/**
 * A person's statements as the screen sees them: how many were taken, the last one's
 * due-total (two decimals; null when it was n/a) and date (yyyy-MM-dd), and one line per
 * statement still standing, oldest first (by date, then the order they were taken).
 */
public record StatementSummary(long personId, long count, String dueTotal, String date, List<Line> lines) {

    /** One statement: its date (yyyy-MM-dd) and due-total (two decimals; null when it was n/a). */
    public record Line(String date, String dueTotal) {
    }
}
