package net.officefloor.hq.app.statements;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StatementRepository extends JpaRepository<Statement, Long> {

    /** The sheet's statements, oldest first. */
    List<Statement> findBySheetIdOrderByPlaceAscIdAsc(String sheetId);

    /** The person's statements, oldest first. */
    List<Statement> findBySheetIdAndPersonIdOrderByPlaceAscIdAsc(String sheetId, Long personId);

    /** The person's last statement, if any. */
    Optional<Statement> findFirstBySheetIdAndPersonIdOrderByPlaceDescIdDesc(String sheetId, Long personId);

    /**
     * Hand the statements of {@code fromId} on {@code fromSheet} to {@code intoId} on {@code intoSheet}, placed before
     * the receiver's own (their order kept), so the receiver's last statement stays theirs — or, having none, becomes
     * the other's.
     */
    default void handOver(String fromSheet, Long fromId, String intoSheet, Long intoId) {
        List<Statement> moved = findBySheetIdAndPersonIdOrderByPlaceAscIdAsc(fromSheet, fromId);
        if (moved.isEmpty()) return;
        List<Statement> own = findBySheetIdAndPersonIdOrderByPlaceAscIdAsc(intoSheet, intoId);
        long shift = own.isEmpty() ? 0 : own.get(0).getPlace() - moved.get(moved.size() - 1).getPlace() - 1;
        for (Statement s : moved) s.moveTo(intoSheet, intoId, s.getPlace() + shift);
        saveAllAndFlush(moved);
    }
}
