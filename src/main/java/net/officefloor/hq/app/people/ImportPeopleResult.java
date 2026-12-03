package net.officefloor.hq.app.people;

/** How many people an import added, and how many existing people it updated. */
public record ImportPeopleResult(int added, int updated) {
}
