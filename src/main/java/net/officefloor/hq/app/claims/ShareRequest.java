package net.officefloor.hq.app.claims;

/** A share of a claim: the person to hold it and their percent (two decimals, more than 0.00). */
public record ShareRequest(Long personId, String share) {
}
