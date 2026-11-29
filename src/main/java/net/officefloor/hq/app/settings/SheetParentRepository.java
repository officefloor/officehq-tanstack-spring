package net.officefloor.hq.app.settings;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SheetParentRepository extends JpaRepository<SheetParent, String> {

    /** The sheet's parent sheet id; empty when it has none. */
    default Optional<String> parentOf(String sheetId) {
        return findById(sheetId).map(SheetParent::getParentId);
    }
}
