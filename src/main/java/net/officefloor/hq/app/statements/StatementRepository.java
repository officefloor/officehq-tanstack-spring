package net.officefloor.hq.app.statements;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StatementRepository extends JpaRepository<Statement, Long> {

    /** The sheet's statements, oldest first. */
    List<Statement> findBySheetIdOrderByIdAsc(String sheetId);
}
