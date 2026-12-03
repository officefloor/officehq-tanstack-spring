package net.officefloor.hq.app.people;

/** Flag a person with {@code reason} (not blank) until {@code until} (blank: the sheet's today). */
public record FlagRequest(String reason, String until) {
}
