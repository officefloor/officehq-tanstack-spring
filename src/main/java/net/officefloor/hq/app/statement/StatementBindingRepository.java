package net.officefloor.hq.app.statement;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StatementBindingRepository extends JpaRepository<StatementBinding, Long> {

    /** The person's bindings, in the order they were made. */
    List<StatementBinding> findBySheetIdAndPersonIdOrderByIdAsc(String sheetId, Long personId);
}
