package net.officefloor.hq.app.sheet;

import jakarta.servlet.http.HttpSession;
import jakarta.validation.constraints.Pattern;
import net.officefloor.hq.app.session.CurrentUser;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Loading a sheet by id. A sheet never loaded before starts empty. */
@RestController
@RequestMapping("/api/sheets")
public class SheetController {

    public record SheetView(String id) {}

    private final SheetService service;

    public SheetController(SheetService service) {
        this.service = service;
    }

    @PostMapping("/{id}/load")
    public SheetView load(@PathVariable @Pattern(regexp = "[A-Za-z0-9._-]{1,200}") String id,
                          HttpSession session) {
        String user = CurrentUser.require(session);
        return new SheetView(service.load(id, user).getId());
    }
}
