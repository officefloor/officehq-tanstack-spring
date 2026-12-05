package net.officefloor.hq.app.search;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Search over a sheet's tree for people by name or alias. */
@RestController
@RequestMapping("/api/sheets/{id}/search")
@Validated
public class TreeSearchController {

    private final TreeSearchService service;

    public TreeSearchController(TreeSearchService service) {
        this.service = service;
    }

    /** The people of the sheet and the other sheets of its tree whose name or an alias contains the text. */
    @GetMapping
    public List<TreeSearchService.Found> search(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String id,
            @RequestParam(name = "text", defaultValue = "") @Size(max = 200) String text) {
        return service.search(id, text);
    }
}
