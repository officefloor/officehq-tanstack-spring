package net.officefloor.hq.app.sheet;

import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.time.LocalDate;
import net.officefloor.hq.app.session.CurrentUser;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Loading a sheet by id (a sheet never loaded before starts empty), and its "today". */
@RestController
@RequestMapping("/api/sheets")
public class SheetController {

    /** The sheet: its id, today, whether archived, and the number of its last bulk settle batch (null when none). */
    public record SheetView(String id, LocalDate today, boolean archived, Integer lastSettleBatch) {
        static SheetView of(Sheet s) {
            return new SheetView(s.getId(), s.getToday(), s.isArchived(),
                    s.getLastSettleBatch() == 0 ? null : s.getLastSettleBatch());
        }
    }

    public record SetToday(@NotNull LocalDate today) {}

    /** The id to clone the sheet to. */
    public record CloneTo(@NotNull @Pattern(regexp = ID) String to) {}

    private static final String ID = "[A-Za-z0-9._-]{1,200}";

    private final SheetService service;
    private final SheetArchiveService archives;
    private final SheetCloneService clones;
    private final net.officefloor.hq.app.settings.SettingService settings;

    public SheetController(SheetService service, SheetArchiveService archives, SheetCloneService clones,
                           net.officefloor.hq.app.settings.SettingService settings) {
        this.settings = settings;
        this.service = service;
        this.archives = archives;
        this.clones = clones;
    }

    @PostMapping("/{id}/load")
    public SheetView load(@PathVariable @Pattern(regexp = ID) String id, HttpSession session) {
        String user = CurrentUser.require(session);
        return SheetView.of(service.load(id, user));
    }

    /** The sheet as the store holds it now. */
    @GetMapping("/{id}")
    public SheetView get(@PathVariable @Pattern(regexp = ID) String id, HttpSession session) {
        String user = CurrentUser.require(session);
        return SheetView.of(service.load(id, user));
    }

    /** Whether a sheet with this id has ever been loaded (asking does not start it). */
    @GetMapping("/{id}/exists")
    public boolean exists(@PathVariable @Pattern(regexp = ID) String id, HttpSession session) {
        CurrentUser.require(session);
        return service.exists(id);
    }

    @PostMapping("/{id}/today")
    public SheetView setToday(@PathVariable @Pattern(regexp = ID) String id,
                              @Valid @RequestBody SetToday body, HttpSession session) {
        String user = CurrentUser.require(session);
        // the permission matrix's today: which roles may change the sheet's today (blank: anyone but a viewer)
        settings.requireMay(id, user, "today");
        return SheetView.of(service.setToday(id, user, body.today()));
    }

    /** Archive the sheet: a steward only, and only once. */
    @PostMapping("/{id}/archive")
    public SheetView archive(@PathVariable @Pattern(regexp = ID) String id, HttpSession session) {
        String user = CurrentUser.require(session);
        return SheetView.of(archives.archive(id, user));
    }

    /** Clone the sheet to a never-used id (a steward only): the clone is returned. */
    @PostMapping("/{id}/clone")
    public SheetView cloneTo(@PathVariable @Pattern(regexp = ID) String id, @Valid @RequestBody CloneTo body,
                             HttpSession session) {
        String user = CurrentUser.require(session);
        return SheetView.of(clones.cloneTo(id, body.to(), user));
    }
}
