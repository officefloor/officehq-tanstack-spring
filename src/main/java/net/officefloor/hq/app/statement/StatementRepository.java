package net.officefloor.hq.app.statement;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StatementRepository extends JpaRepository<Statement, Long> {

    /** The sheet's statements, in the order they were taken. */
    List<Statement> findBySheetIdOrderByIdAsc(String sheetId);

    /** The person's statements. */
    List<Statement> findByPersonId(Long personId);

    /** The person's statements, first to last. */
    List<Statement> findByPersonIdOrderByListOrderAscIdAsc(Long personId);

    /** The person's last statement, if any. */
    Optional<Statement> findFirstBySheetIdAndPersonIdOrderByListOrderDescIdDesc(String sheetId, Long personId);

    /**
     * Carry person `fromPersonId`'s statements to person `toPersonId` on sheet `toSheetId` (who received
     * them by a merge or a transfer): they count among that person's statements, in the order they were
     * taken, placed before that person's own, so the last stays that person's own (or, having none,
     * becomes the last of those carried).
     */
    default void carry(Long fromPersonId, String toSheetId, Long toPersonId) {
        List<Statement> moving = findByPersonIdOrderByListOrderAscIdAsc(fromPersonId);
        if (moving.isEmpty()) {
            return;
        }
        long first = findByPersonIdOrderByListOrderAscIdAsc(toPersonId).stream()
                .mapToLong(Statement::getListOrder).min().orElse(1L);
        long order = first - moving.size();
        for (Statement s : moving) {
            s.carryTo(toSheetId, toPersonId, order++);
        }
        saveAllAndFlush(moving);
    }
}
