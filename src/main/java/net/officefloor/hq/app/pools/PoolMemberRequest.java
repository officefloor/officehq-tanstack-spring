package net.officefloor.hq.app.pools;

/**
 * A member added from a pool's row: the person's id, or the id of the pool joining as a member
 * (exactly one), and the share percent (two decimals).
 */
public record PoolMemberRequest(Long personId, Long poolId, String share) {
}
