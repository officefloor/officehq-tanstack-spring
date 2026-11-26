package net.officefloor.hq.app;

/**
 * A change to a sheet that must be written to the audit file. Publish it inside the transaction
 * that makes the change; {@link AuditListener} writes it only once that transaction commits, so a
 * refused (rolled back) change writes nothing.
 *
 * @param event  the event name, e.g. PERSON_ADDED
 * @param sheet  the sheet id
 * @param by     the signed-in user
 * @param fields the remaining fields, already formatted as {@code key=value} in order
 */
public record AuditEvent(String event, String sheet, String by, String... fields) {

    /** The record as one audit line: event, sheet, by, then the fields, single-space separated. */
    public String line() {
        StringBuilder b = new StringBuilder(event).append(" sheet=").append(sheet).append(" by=").append(by);
        for (String f : fields) {
            b.append(' ').append(f);
        }
        return b.toString();
    }
}
