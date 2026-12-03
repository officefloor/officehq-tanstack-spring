package net.officefloor.hq.app.claims;

/** How many selected claims a bulk reassign moved and how many it refused. */
public record BulkReassignResult(int reassigned, int refused) {
}
