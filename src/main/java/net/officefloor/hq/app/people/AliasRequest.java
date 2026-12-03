package net.officefloor.hq.app.people;

/** Add an alias to a person; a blank alias is refused (400). */
public record AliasRequest(String alias) {
}
