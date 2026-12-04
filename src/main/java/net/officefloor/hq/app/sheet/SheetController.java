package net.officefloor.hq.app.sheet;

import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import net.officefloor.hq.app.access.AccessService;
import net.officefloor.hq.app.session.CurrentUser;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Load a sheet by id (made empty on first load), read it, change its today, archive it and clone it. Signed-in only. */
@RestController
@RequestMapping("/api/sheets")
public class SheetController {

    private final SheetService sheets;
    private final CurrentUser currentUser;
    private final AccessService access;
    private final SheetParents parents;
    private final SheetCloneService clones;

    public SheetController(SheetService sheets, CurrentUser currentUser, AccessService access,
            SheetParents parents, SheetCloneService clones) {
        this.clones = clones;
        this.parents = parents;
        this.sheets = sheets;
        this.access = access;
        this.currentUser = currentUser;
    }

    @PostMapping("/load")
    public SheetView load(@Valid @RequestBody LoadSheetRequest request, HttpSession session) {
        currentUser.require(session);
        return SheetView.of(sheets.load(request.id().trim()));
    }

    @GetMapping("/{id}")
    public SheetView get(@PathVariable String id, HttpSession session) {
        currentUser.require(session);
        return SheetView.of(sheets.load(id));
    }

    /**
     * The sheet's descendants (its children, their children and so on), nearest first: the sheets
     * its consolidated figures take in besides its own.
     */
    @GetMapping("/{id}/descendants")
    public List<String> descendants(@PathVariable String id, HttpSession session) {
        currentUser.require(session);
        return parents.descendants(id);
    }

    @PutMapping("/{id}/today")
    public SheetView setToday(@PathVariable String id, @Valid @RequestBody SetTodayRequest request,
            HttpSession session) {
        String user = currentUser.require(session);
        // the permission matrix decides who may change it (blank: anyone but a viewer)
        access.refuseUnlessAllowed(id, user, "today", "change the sheet's today");
        return SheetView.of(sheets.setToday(id, user, request.today()));
    }

    /** A steward archives the sheet; anyone else is refused (403), as is a sheet already archived. */
    @PostMapping("/{id}/archive")
    public SheetView archive(@PathVariable String id, HttpSession session) {
        String user = currentUser.require(session);
        return SheetView.of(access.archive(id, user));
    }

    /** A steward clones the sheet to another id, one never used; anyone else, or a used id, is refused. */
    @PostMapping("/{id}/clone")
    public CloneSheetResult cloneSheet(@PathVariable String id, @Valid @RequestBody CloneSheetRequest request,
            HttpSession session) {
        String user = currentUser.require(session);
        return new CloneSheetResult(clones.cloneSheet(id, user, request.to()));
    }
}
