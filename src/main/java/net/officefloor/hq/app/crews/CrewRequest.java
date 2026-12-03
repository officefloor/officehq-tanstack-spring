package net.officefloor.hq.app.crews;

/** The crew form: its name (trimmed; blank is refused) and its lead's person id. */
public record CrewRequest(String name, Long leadId) {
}
