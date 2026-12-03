package net.officefloor.hq.app.pools;

/**
 * A member added from a pool's row: the person's id, or the id of the pool joining as a member
 * (exactly one), the share percent (two decimals), and the optional from- and to-dates (yyyy-mm-dd,
 * inclusive; blank is open).
 */
public record PoolMemberRequest(Long personId, Long poolId, String share, String from, String to) {
}
