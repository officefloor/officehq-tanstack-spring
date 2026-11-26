package net.officefloor.hq.app.sheet;

/**
 * Published, inside the change's transaction, once the sheet's today has been set to a new date and
 * before the rollup lines of the change are written.
 */
public record TodayChanged(String sheetId, String user) {
}
