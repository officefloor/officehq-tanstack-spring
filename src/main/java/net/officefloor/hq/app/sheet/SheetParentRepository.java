package net.officefloor.hq.app.sheet;

import java.util.ArrayList;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface SheetParentRepository extends JpaRepository<SheetParent, String> {

    /** How many levels up a sheet falls back on its ancestors' rates. */
    int RATE_LEVELS = 3;

    /** The sheet's parent sheet id, or null when it has none. */
    default String parentOf(String sheetId) {
        return findById(sheetId).map(SheetParent::getParentSheet).orElse(null);
    }

    /** The links naming {@code parentSheet} as their parent: the sheet's children. */
    List<SheetParent> findByParentSheet(String parentSheet);

    /** The sheet's descendants (its children, their children, and so on), each once, nearest first. */
    default List<String> descendants(String sheetId) {
        List<String> out = new ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>(List.of(sheetId));
        java.util.ArrayDeque<String> queue = new java.util.ArrayDeque<>(List.of(sheetId));
        while (!queue.isEmpty()) {
            for (SheetParent link : findByParentSheet(queue.poll())) {
                String child = link.getChildSheet();
                if (seen.add(child)) {
                    out.add(child);
                    queue.add(child);
                }
            }
        }
        return out;
    }

    /** The sheet's ancestors, nearest first, at most {@code levels} of them (stopping at a repeat). */
    default List<String> ancestors(String sheetId, int levels) {
        List<String> out = new ArrayList<>();
        String at = sheetId;
        while (out.size() < levels) {
            at = parentOf(at);
            if (at == null || at.equals(sheetId) || out.contains(at)) {
                break;
            }
            out.add(at);
        }
        return out;
    }

    /** The sheet the sheet was cloned from, or null when it was not made by a clone. */
    @Query(value = "SELECT cloned_from FROM sheet WHERE id = ?1", nativeQuery = true)
    String clonedFromOf(String sheetId);

    /**
     * The sheets whose rates the sheet falls back on, in order: its ancestors (up to {@link #RATE_LEVELS}
     * up), then, when it was cloned, the sheet it was cloned from, that sheet's ancestors and its source,
     * and so on; each once, never the sheet itself.
     */
    default List<String> rateSources(String sheetId) {
        List<String> out = new ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>(List.of(sheetId));
        String at = sheetId;
        while (at != null) {
            for (String ancestor : ancestors(at, RATE_LEVELS)) {
                if (seen.add(ancestor)) {
                    out.add(ancestor);
                }
            }
            String source = clonedFromOf(at);
            if (source == null || !seen.add(source)) {
                break;
            }
            out.add(source);
            at = source;
        }
        return out;
    }
}
