package net.officefloor.hq.app.search;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheet}")
@Validated
public class TreeSearchController {

    /**
     * A person found: their sheet, name, grade in force on their sheet's today, and due-total as shown
     * ("n/a" where unknown).
     */
    public record FoundView(String sheet, String name, String grade, String dueTotal) {
    }

    private final TreeSearchService service;

    public TreeSearchController(TreeSearchService service) {
        this.service = service;
    }

    /** The people of the sheet's tree whose name or an alias contains the text (case ignored). */
    @GetMapping("/search")
    public List<FoundView> search(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @RequestParam(required = false, defaultValue = "") @Size(max = 100) String text) {
        return service.search(sheet.strip(), text).stream()
                .map(f -> new FoundView(f.sheet(), f.name(), f.grade().name(),
                        f.dueTotal() == null ? "n/a" : f.dueTotal().setScale(2).toPlainString()))
                .toList();
    }
}
