package net.officefloor.hq.app.search;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** The people of a sheet's whole tree, for the tree export. */
@RestController
@Validated
public class TreePeopleController {

    private final TreeSearchService service;

    public TreePeopleController(TreeSearchService service) {
        this.service = service;
    }

    /**
     * Every person of the sheet and of the other sheets of its tree: the sheet's own people first in
     * list order, then the other sheets' by sheet id, each in list order.
     */
    @GetMapping("/api/sheets/{id}/tree-people")
    public List<TreeSearchService.Found> treePeople(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String id) {
        return service.treePeople(id);
    }
}
