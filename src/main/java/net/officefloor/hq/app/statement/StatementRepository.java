package net.officefloor.hq.app.statement;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface StatementRepository extends JpaRepository<Statement, Long> {

    /** The sheet's statements, oldest first (in their place, then as taken). */
    List<Statement> findBySheetIdOrderByListSeqAscIdAsc(String sheetId);

    /** The person's last statement, if any. */
    java.util.Optional<Statement> findFirstBySheetIdAndPersonIdOrderByListSeqDescIdDesc(String sheetId, Long personId);

    /** The next place for a statement. */
    @Query(value = "SELECT NEXT VALUE FOR statement_list_seq", nativeQuery = true)
    long nextListSeq();
}
