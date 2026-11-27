package net.officefloor.hq.app.pool;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PoolMemberRepository extends JpaRepository<PoolMember, Long> {

    /** A sheet's pool members, in the order they were added. */
    List<PoolMember> findBySheetIdOrderByIdAsc(String sheetId);

    boolean existsByPoolIdAndPersonId(Long poolId, Long personId);
}
