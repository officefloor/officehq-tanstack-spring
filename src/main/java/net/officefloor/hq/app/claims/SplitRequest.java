package net.officefloor.hq.app.claims;

/** The amount (up to two decimals) to split off an OPEN claim: more than 0.00 and less than its amount. */
public record SplitRequest(String amount) {
}
