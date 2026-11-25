package net.officefloor.hq.app.person;

import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Search the people of a sheet's tree by name or alias (see {@link TreeSearchService}). */
@RestController
@RequestMapping("/api/sheets/{sheetId}/tree-search")
public class TreeSearchController {

    private final TreeSearchService service;

    public TreeSearchController(TreeSearchService service) {
        this.service = service;
    }

    @GetMapping
    public List<TreeSearchService.Found> search(@PathVariable String sheetId,
                                                @RequestParam(defaultValue = "") String q) {
        return service.search(sheetId, q);
    }
}
