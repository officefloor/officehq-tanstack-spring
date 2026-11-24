package net.officefloor.hq.app.statement;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StatementRepository extends JpaRepository<Statement, Long> {

    /** The sheet's statements in the order they were taken. */
    List<Statement> findBySheetIdOrderByIdAsc(String sheetId);

    /** The person's statements in the order they were taken. */
    List<Statement> findBySheetIdAndPersonIdOrderByIdAsc(String sheetId, Long personId);

    /** The person's last statement, if any: their own last one, else the last carried to them. */
    default Optional<Statement> findLast(String sheetId, Long personId) {
        return Statement.last(findBySheetIdAndPersonIdOrderByIdAsc(sheetId, personId));
    }
}
