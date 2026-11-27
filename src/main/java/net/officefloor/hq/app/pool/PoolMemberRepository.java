package net.officefloor.hq.app.pool;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PoolMemberRepository extends JpaRepository<PoolMember, Long> {

    /** A sheet's pool members, in the order they were added. */
    List<PoolMember> findBySheetIdOrderByIdAsc(String sheetId);

    /** A person's pool memberships, in the order they were added. */
    List<PoolMember> findByPersonIdOrderByIdAsc(Long personId);

    java.util.Optional<PoolMember> findByPoolIdAndPersonId(Long poolId, Long personId);

    boolean existsByPoolIdAndPersonId(Long poolId, Long personId);

    /** Whether a pool is already a member of some pool. */
    boolean existsByMemberPoolId(Long memberPoolId);
}
