package net.officefloor.hq.app.claims;

/** How many selected claims a bulk void voided and how many it refused. */
public record BulkVoidResult(int voided, int refused) {
}
