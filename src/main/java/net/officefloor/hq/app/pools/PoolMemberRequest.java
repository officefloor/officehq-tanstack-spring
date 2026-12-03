package net.officefloor.hq.app.pools;

/** A member added from a pool's row: the person's id and their share percent (two decimals). */
public record PoolMemberRequest(Long personId, String share) {
}
