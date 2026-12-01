package net.officefloor.hq.app.claims;

/** How many selected claims a bulk settle settled (or made PENDING) and how many it refused. */
public record BulkSettleResult(int settled, int refused) {
}
