package net.officefloor.hq.app.people;

/** Retire a person from a date (yyyy-mm-dd); blank means the sheet's today. */
public record RetireRequest(String date) {
}
