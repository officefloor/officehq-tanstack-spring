package net.officefloor.hq.app.treesearch;

import jakarta.servlet.http.HttpSession;
import java.util.List;
import net.officefloor.hq.app.session.CurrentUser;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Searches the people of the sheet's tree by name or alias. Signed-in only. */
@RestController
@RequestMapping("/api/sheets/{sheetId}/tree-search")
public class TreeSearchController {

    private final TreeSearchService search;
    private final CurrentUser currentUser;

    public TreeSearchController(TreeSearchService search, CurrentUser currentUser) {
        this.search = search;
        this.currentUser = currentUser;
    }

    @GetMapping
    public List<String> search(@PathVariable String sheetId, @RequestParam(defaultValue = "") String name,
            HttpSession session) {
        currentUser.require(session);
        return search.search(sheetId, name);
    }

    /** The people of the sheet's whole tree, for the tree export. */
    @GetMapping("/tree")
    public List<TreeSearchService.TreePerson> tree(@PathVariable String sheetId, HttpSession session) {
        currentUser.require(session);
        return search.tree(sheetId);
    }
}
