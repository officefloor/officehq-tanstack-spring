package net.officefloor.hq.app.sheet;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SheetParentRepository extends JpaRepository<SheetParent, String> {

    /** The sheets naming the given sheet as their parent, by id. */
    List<SheetParent> findByParentIdOrderByChildIdAsc(String parentId);
}
