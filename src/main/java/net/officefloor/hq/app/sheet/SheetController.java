package net.officefloor.hq.app.sheet;

import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import net.officefloor.hq.app.session.CurrentUser;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Load a sheet by id (made empty on first load). Only a signed-in user may load one. */
@RestController
@RequestMapping("/api/sheets")
public class SheetController {

    private final SheetService sheets;
    private final CurrentUser currentUser;

    public SheetController(SheetService sheets, CurrentUser currentUser) {
        this.sheets = sheets;
        this.currentUser = currentUser;
    }

    @PostMapping("/load")
    public SheetView load(@Valid @RequestBody LoadSheetRequest request, HttpSession session) {
        currentUser.require(session);
        return SheetView.of(sheets.load(request.id().trim()));
    }
}
