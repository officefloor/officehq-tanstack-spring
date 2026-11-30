package net.officefloor.hq.app.pool;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PoolMemberRepository extends JpaRepository<PoolMember, Long> {

    /** The members of the sheet's pools, in the order they were added. */
    List<PoolMember> findBySheetIdOrderByIdAsc(String sheetId);

    boolean existsByPoolIdAndPersonId(Long poolId, Long personId);
}
