package net.officefloor.hq.app.pools;

import java.util.List;

/**
 * A pool as the screen sees it: its members in the order added, the total share (a retired
 * member's share counting 0.00) and whether that total is exactly 100.00.
 */
public record PoolView(Long id, String name, List<Member> members, String totalShare, boolean balanced) {

    /** A member: the person's id and name, their share, and whether they are retired. */
    public record Member(Long personId, String name, String share, boolean retired) {
    }
}
