package net.officefloor.hq.app.rollup;

import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets")
public class TreeSearchController {

    /** A line as the screen shows it: the grade in force on the sheet's today (null: none), and the
     *  due-total as two-decimal text, or n/a. */
    public record FoundView(String sheet, String name, String grade, String dueTotal) {
    }

    private final TreeSearchService service;

    public TreeSearchController(TreeSearchService service) {
        this.service = service;
    }

    /** Everyone over the sheet's tree whose name or an alias contains `q`, case ignored. */
    @GetMapping("/{id}/tree-search")
    public List<FoundView> search(@PathVariable String id, @RequestParam(defaultValue = "") String q) {
        return service.search(id.trim(), q).stream()
                .map(f -> new FoundView(f.sheetId(), f.name(), f.grade(),
                        f.dueTotal() == null ? "n/a" : f.dueTotal().setScale(2).toPlainString()))
                .toList();
    }
}
