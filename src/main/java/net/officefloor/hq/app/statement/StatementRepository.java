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

    /**
     * Carry a person's statements to the person who receives them (by a merge or a transfer): the
     * receiver's statements become the carried ones followed by their own, so their count is their
     * own plus the other's and their last statement stays theirs (or, having none, is the other's).
     */
    default void carry(List<Statement> carried, String sheetId, Long intoId) {
        List<Statement> own = findBySheetIdAndPersonIdOrderByIdAsc(sheetId, intoId);
        List<Statement> copies = new java.util.ArrayList<>();
        carried.forEach(s -> copies.add(s.copyFor(sheetId, intoId)));
        own.forEach(s -> copies.add(s.copyFor(sheetId, intoId)));
        deleteAll(carried);
        deleteAll(own);
        flush();
        copies.forEach(this::save);
        flush();
    }
}
