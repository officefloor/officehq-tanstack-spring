package net.officefloor.hq.app.pool;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PoolMemberRepository extends JpaRepository<PoolMember, Long> {

    /** The pools' members, in the order they were added. */
    List<PoolMember> findByPoolIdInOrderByIdAsc(Collection<Long> poolIds);

    /** The pools a person is a member of, in the order they were added. */
    List<PoolMember> findByPersonIdOrderByIdAsc(Long personId);

    java.util.Optional<PoolMember> findByPoolIdAndPersonId(Long poolId, Long personId);

    /** The membership of a pool in another pool, if any. */
    java.util.Optional<PoolMember> findByMemberPoolId(Long memberPoolId);

    boolean existsByPoolIdAndPersonId(Long poolId, Long personId);
}
