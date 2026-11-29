package net.officefloor.hq.app.settings;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SheetParentRepository extends JpaRepository<SheetParent, String> {

    /** The sheet's parent sheet id; empty when it has none. */
    default Optional<String> parentOf(String sheetId) {
        return findById(sheetId).map(SheetParent::getParentId);
    }

    /** The sheets naming this one as their parent. */
    List<SheetParent> findByParentIdOrderByChildId(String parentId);

    /** The sheet's descendants — its children, their children, and so on — each once, nearest first; never the sheet
     *  itself. */
    default List<String> descendantsOf(String sheetId) {
        Set<String> seen = new LinkedHashSet<>();
        seen.add(sheetId);
        List<String> queue = new ArrayList<>(List.of(sheetId));
        for (int i = 0; i < queue.size(); i++) {
            for (SheetParent child : findByParentIdOrderByChildId(queue.get(i))) {
                if (seen.add(child.getChildId())) queue.add(child.getChildId());
            }
        }
        return queue.subList(1, queue.size());
    }
}
