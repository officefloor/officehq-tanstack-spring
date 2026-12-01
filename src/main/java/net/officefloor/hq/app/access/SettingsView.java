package net.officefloor.hq.app.access;

/**
 * The sheet's settings as the screen sees them: the clerk limit (two decimals), null for none; the
 * floor (two decimals); the terms (whole days); the late percent (two decimals).
 */
public record SettingsView(String clerkLimit, String floor, int terms, String latePct) {
}
