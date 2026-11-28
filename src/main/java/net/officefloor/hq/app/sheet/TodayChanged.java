package net.officefloor.hq.app.sheet;

/** The sheet's today has been changed (not yet committed): published inside the change, before the figures it moved
 *  are audited, so listeners may make the changes a new today brings with it in the same transaction. */
public record TodayChanged(String sheetId, String user) {}
