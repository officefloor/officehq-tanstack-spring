package net.officefloor.hq.app.audit;

/**
 * A change made to a sheet, published by the service that makes it and written to the audit file
 * once the change is committed. Each record renders as one audit line: the event, then
 * {@code sheet=} and {@code by=}, then its own fields in order.
 */
public interface SheetChange {

    String event();

    String sheetId();

    String user();

    /** The change's own fields, already formatted as {@code key=value} pairs separated by single spaces. */
    String fields();

    default String line() {
        return event() + " sheet=" + sheetId() + " by=" + user() + " " + fields();
    }
}
