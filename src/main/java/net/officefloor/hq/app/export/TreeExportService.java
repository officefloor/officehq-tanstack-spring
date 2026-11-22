package net.officefloor.hq.app.export;

import net.officefloor.hq.app.search.TreeSearchService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The tree export: a header line {@code sheet,name,grade,due-total}, then one line per person of the
 * sheet's whole tree (retired included): the sheet's people first in list order, then the other
 * sheets' by sheet id, each in its list order, with the grade in force on their sheet's today and
 * the due-total as their sheet shows it ("n/a" where unknown). Quoting and line ends as the people
 * export.
 */
@Service
public class TreeExportService {

    private final TreeSearchService tree;

    public TreeExportService(TreeSearchService tree) {
        this.tree = tree;
    }

    @Transactional(readOnly = true)
    public String csv(String sheet) {
        StringBuilder out = new StringBuilder("sheet,name,grade,due-total\n");
        // An empty search text matches every person of the tree, in the tree's order.
        for (TreeSearchService.Found f : tree.search(sheet, "")) {
            out.append(PeopleExportService.field(f.sheet())).append(',')
                    .append(PeopleExportService.field(f.name())).append(',')
                    .append(PeopleExportService.field(f.grade().name())).append(',')
                    .append(PeopleExportService.field(
                            f.dueTotal() == null ? "n/a" : f.dueTotal().setScale(2).toPlainString()))
                    .append('\n');
        }
        return out.toString();
    }
}
