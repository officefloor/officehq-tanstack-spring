package net.officefloor.hq.app.sheet;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/**
 * Each sheet's parent sheet (not dated). A grade with no rate in force on a date on a sheet takes
 * its parent's rate for that grade and date, then the parent's parent's, up to {@link #LEVELS}
 * levels up.
 */
@Component
public class SheetParents {

    /** How many levels up a rate is looked for. */
    public static final int LEVELS = 3;

    private final SheetParentRepository parents;
    private final SheetRepository sheets;

    public SheetParents(SheetParentRepository parents, SheetRepository sheets) {
        this.parents = parents;
        this.sheets = sheets;
    }

    /** The sheet's parent sheet id; null when it names none. */
    public String parentOf(String sheetId) {
        return parents.findById(sheetId).map(SheetParent::getParentId).orElse(null);
    }

    /** The sheet's ancestors, nearest first, at most {@link #LEVELS} of them. */
    public List<String> ancestors(String sheetId) {
        List<String> found = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>(List.of(sheetId));
        String next = parentOf(sheetId);
        while (next != null && found.size() < LEVELS && seen.add(next)) {
            found.add(next);
            next = parentOf(next);
        }
        return found;
    }

    /**
     * The other sheets of the sheet's tree: all its ancestors (nearest first, however many levels
     * up), then all its descendants (nearest first); never the sheet itself, each once.
     */
    public List<String> treeOf(String sheetId) {
        Set<String> seen = new LinkedHashSet<>(List.of(sheetId));
        for (String up = parentOf(sheetId); up != null && seen.add(up); up = parentOf(up)) {
            // collected in seen
        }
        seen.addAll(descendants(sheetId));
        seen.remove(sheetId);
        return new ArrayList<>(seen);
    }

    /**
     * The sheet's descendants — its children (the sheets naming it as their parent), their
     * children and so on, all levels down — each once, nearest first; never the sheet itself.
     */
    public List<String> descendants(String sheetId) {
        List<String> found = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>(List.of(sheetId));
        for (int i = -1; i < found.size(); i++) {
            String of = i < 0 ? sheetId : found.get(i);
            for (SheetParent child : parents.findByParentIdOrderByChildIdAsc(of)) {
                if (seen.add(child.getChildId())) {
                    found.add(child.getChildId());
                }
            }
        }
        return found;
    }

    /**
     * Checks the parent the sheet is to name (blank: none): refused (400) when it is the sheet
     * itself, a sheet never loaded, or a sheet that has this sheet as an ancestor. Returns the
     * parent id to keep, null for none.
     */
    public String check(String sheetId, String parent) {
        String id = parent == null ? "" : parent.strip();
        if (id.isEmpty()) {
            return null;
        }
        if (id.equals(sheetId)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a sheet cannot be its own parent");
        }
        if (!sheets.existsById(id)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "no such sheet: " + id);
        }
        Set<String> seen = new LinkedHashSet<>();
        for (String up = id; up != null && seen.add(up); up = parentOf(up)) {
            if (up.equals(sheetId)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, id + " has this sheet as an ancestor");
            }
        }
        return id;
    }

    /** Names the sheet's parent (null: none). */
    public void set(String sheetId, String parent) {
        if (parent == null) {
            parents.findById(sheetId).ifPresent(p -> {
                parents.delete(p);
                parents.flush();
            });
            return;
        }
        SheetParent row = parents.findById(sheetId).orElseGet(() -> new SheetParent(sheetId, parent));
        row.setParentId(parent);
        parents.saveAndFlush(row);
    }
}
