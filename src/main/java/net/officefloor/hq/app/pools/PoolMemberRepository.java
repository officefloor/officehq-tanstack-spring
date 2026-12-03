package net.officefloor.hq.app.pools;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PoolMemberRepository extends JpaRepository<PoolMember, Long> {

    /** The sheet's pool members, in the order they were added. */
    List<PoolMember> findBySheetIdOrderByIdAsc(String sheetId);

    boolean existsByPoolIdAndPersonId(Long poolId, Long personId);

    boolean existsByMemberPoolId(Long memberPoolId);
}
