package net.officefloor.hq.app.access;

/**
 * The sheet's settings as the screen sees them: the clerk limit (two decimals), null for none; the
 * floor (two decimals); the terms (whole days); the late percent (two decimals); the
 * policy date (yyyy-MM-dd), null when blank (the sheet's today); the period numbering from-date
 * (yyyy-MM-dd), null when blank (off).
 */
public record SettingsView(String clerkLimit, String floor, int terms, String latePct, String policyDate,
        String periodNumberingFrom) {
}
