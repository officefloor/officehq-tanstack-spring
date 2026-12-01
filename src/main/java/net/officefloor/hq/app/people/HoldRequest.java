package net.officefloor.hq.app.people;

/** Put a person on hold from {@code from} (blank: the sheet's today) to {@code to} (blank: open ended). */
public record HoldRequest(String from, String to) {
}
