package net.officefloor.hq.app.sheet;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SheetRepository extends JpaRepository<Sheet, String> {

    /** The sheet, locked for update until the transaction ends. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from Sheet s where s.id = :id")
    Optional<Sheet> findLockedById(@Param("id") String id);

    /** Whether the sheet is archived, read without loading the sheet itself (empty for a new id). */
    @Query("select s.archived from Sheet s where s.id = :id")
    Optional<Boolean> findArchivedById(@Param("id") String id);

    /** The ids of the sheets naming the given sheet as their parent (its children). */
    @Query("select s.id from Sheet s where s.parentId = :parentId order by s.id")
    List<String> findIdsByParentId(@Param("parentId") String parentId);
}
