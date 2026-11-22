package net.officefloor.hq.app.pool;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PoolMemberRepository extends JpaRepository<PoolMember, Long> {

    /** The members of these pools, in the order they were added. */
    List<PoolMember> findByPoolIdInOrderByIdAsc(Collection<Long> poolIds);

    /** The person's memberships, in the order they were added. */
    List<PoolMember> findByPersonIdOrderByIdAsc(Long personId);

    java.util.Optional<PoolMember> findByPoolIdAndPersonId(Long poolId, Long personId);

    /** The membership of a pool in another pool, if it has one. */
    java.util.Optional<PoolMember> findByMemberPoolId(Long memberPoolId);

    boolean existsByPoolIdAndPersonId(Long poolId, Long personId);
}
