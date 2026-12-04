package net.officefloor.hq.app.statement;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StatementRepository extends JpaRepository<Statement, Long> {

    /** The sheet's statements, oldest first. */
    List<Statement> findBySheetIdOrderByIdAsc(String sheetId);

    /** The person's last statement on the sheet, if any. */
    java.util.Optional<Statement> findFirstBySheetIdAndPersonIdOrderByIdDesc(String sheetId, Long personId);

    /** The person's statements on the sheet, oldest first. */
    List<Statement> findBySheetIdAndPersonIdOrderByIdAsc(String sheetId, Long personId);
}
