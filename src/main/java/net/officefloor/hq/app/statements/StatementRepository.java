package net.officefloor.hq.app.statements;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface StatementRepository extends JpaRepository<Statement, Long> {

    /** The sheet's statements, oldest first. */
    @Query("select s from Statement s where s.sheetId = ?1 and s.away = false order by s.place asc, s.id asc")
    List<Statement> findBySheetIdOrderByPlaceAscIdAsc(String sheetId);

    /** The person's statements, oldest first. */
    @Query("select s from Statement s where s.sheetId = ?1 and s.personId = ?2 and s.away = false"
            + " order by s.place asc, s.id asc")
    List<Statement> findBySheetIdAndPersonIdOrderByPlaceAscIdAsc(String sheetId, Long personId);

    /** The person's last statement, if any. */
    default Optional<Statement> findFirstBySheetIdAndPersonIdOrderByPlaceDescIdDesc(String sheetId, Long personId) {
        List<Statement> all = findBySheetIdAndPersonIdOrderByPlaceAscIdAsc(sheetId, personId);
        return all.isEmpty() ? Optional.empty() : Optional.of(all.get(all.size() - 1));
    }

    /** The person's statements left behind on sheets they were transferred from (away), oldest first. */
    @Query("select s from Statement s where s.personId = ?1 and s.away = true order by s.place asc, s.id asc")
    List<Statement> findAwayByPersonId(Long personId);

    /** Drop the person's statements left behind on sheets other than {@code keepSheet} (null: on every sheet). */
    default void dropAway(Long personId, String keepSheet) {
        List<Statement> gone = findAwayByPersonId(personId).stream()
                .filter(s -> keepSheet == null || !keepSheet.equals(s.getSheetId())).toList();
        if (gone.isEmpty()) return;
        deleteAll(gone);
        flush();
    }

    /** Bring back the person's statements left behind on {@code sheetId}, as they were. */
    default void bringBack(String sheetId, Long personId) {
        List<Statement> back = findAwayByPersonId(personId).stream()
                .filter(s -> sheetId.equals(s.getSheetId())).toList();
        back.forEach(s -> s.setAway(false));
        saveAllAndFlush(back);
    }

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
