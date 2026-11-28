package net.officefloor.hq.app.statement;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface StatementRepository extends JpaRepository<Statement, Long> {

    /** The statements taken on a sheet, each person's in the order they stand (the last last). */
    @Query("SELECT s FROM Statement s WHERE s.sheetId = ?1 ORDER BY COALESCE(s.rankAt, s.id) ASC, s.id ASC")
    List<Statement> findBySheetIdOrderByIdAsc(String sheetId);

    /** Drop every statement taken of a person. */
    void deleteBySheetIdAndPersonId(String sheetId, Long personId);

    /** A person's statements on a sheet, the last first. */
    @Query("SELECT s FROM Statement s WHERE s.sheetId = ?1 AND s.personId = ?2"
            + " ORDER BY COALESCE(s.rankAt, s.id) DESC, s.id DESC")
    List<Statement> findBySheetIdAndPersonIdOrderByIdDesc(String sheetId, Long personId);

    /**
     * Carry a person's statements to the person receiving them in a merge or a transfer: the receiver's
     * count becomes their own plus these, and their last statement stays their own — these stand before
     * the receiver's own (or, the receiver having none, in the order they stood). The originals stay
     * for the caller to drop with the person.
     */
    default void carry(String fromSheet, Long fromPerson, String toSheet, Long toPerson) {
        List<Statement> moving = new java.util.ArrayList<>(findBySheetIdAndPersonIdOrderByIdDesc(fromSheet, fromPerson));
        java.util.Collections.reverse(moving);
        if (moving.isEmpty()) {
            return;
        }
        List<Statement> own = findBySheetIdAndPersonIdOrderByIdDesc(toSheet, toPerson);
        long start = own.isEmpty() ? Long.MIN_VALUE : own.get(own.size() - 1).getRank() - moving.size();
        List<Statement> copies = new java.util.ArrayList<>();
        for (int i = 0; i < moving.size(); i++) {
            Statement s = moving.get(i);
            copies.add(s.copyTo(toSheet, toPerson, own.isEmpty() ? s.getRank() : start + i));
        }
        saveAllAndFlush(copies);
    }
}
