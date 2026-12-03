package net.officefloor.hq.app.claims;

/** How many selected claims a bulk re-date re-dated and how many it refused. */
public record BulkRedateResult(int redated, int refused) {
}
