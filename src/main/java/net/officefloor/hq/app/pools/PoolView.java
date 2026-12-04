package net.officefloor.hq.app.pools;

import java.util.List;

/**
 * A pool as the screen sees it: its members in the order added, the total share (a retired
 * member's share counting as given) and whether that total is exactly 100.00; {@code crew} when
 * it is a crew shown as a pool (its id the crew's; no members are added to it as a pool).
 */
public record PoolView(Long id, String name, List<Member> members, String totalShare, boolean balanced,
        boolean crew) {

    /**
     * A member: the person's id and name (or, for a pool as a member, null and the pool's name with
     * its id as poolId), the share, whether retired, and the cut of the pool's pot (two decimals),
     * null when the pool is not balanced, has no pot, or the member's dates leave out the sheet's
     * today; the membership's from- and to-dates (null when open); and, for every period whose
     * to-date is on or before the sheet's today, the member's cut as it stood at the end of that
     * period (null when there was none); for a closed or soft-closed period (listed whatever its
     * to-date), the cut fixed when it was closed.
     */
    public record Member(Long personId, Long poolId, String name, String share, boolean retired, String cut,
            String from, String to, List<PeriodCut> periodCuts) {

        public Member(Long personId, Long poolId, String name, String share, boolean retired, String cut,
                String from, String to) {
            this(personId, poolId, name, share, retired, cut, from, to, List.of());
        }

        /** This member with its cuts at the end of each ended period. */
        public Member withPeriodCuts(List<PeriodCut> cuts) {
            return new Member(personId, poolId, name, share, retired, cut, from, to, cuts);
        }
    }

    /** A member's cut at the end of a period (two decimals), null when there was none. */
    public record PeriodCut(String period, String cut) {
    }
}
