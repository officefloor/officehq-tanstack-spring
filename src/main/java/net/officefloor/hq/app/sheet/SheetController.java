package net.officefloor.hq.app.sheet;

import net.officefloor.hq.app.access.AccessService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets")
public class SheetController {

    public record LoadRequest(
            @NotBlank @Size(max = 200) @Pattern(regexp = "\\S+") String id,
            @NotBlank @Size(max = 200) String user) {
    }

    public record TodayRequest(@NotNull LocalDate today, @NotBlank @Size(max = 200) String user) {
    }

    public record CloneRequest(
            @NotBlank @Size(max = 200) @Pattern(regexp = "\\s*\\S+\\s*") String to,
            @NotBlank @Size(max = 200) String user) {
    }

    /** The id of the sheet a clone was made at. */
    public record CloneView(String to) {
    }

    public record UserRequest(@NotBlank @Size(max = 200) String user) {
    }

    /** The sheet as the screen shows it; {@code lastSettleBatch} the number of its last bulk settle batch, null when none. */
    /** {@code realToday} the sheet's real today: its today, unless the screen previews another date. */
    public record SheetView(String id, LocalDate today, boolean archived, Long lastSettleBatch, LocalDate realToday) {
    }

    private SheetView view(Sheet sheet) {
        return view(sheet, sheet.getToday());
    }

    private SheetView view(Sheet sheet, LocalDate realToday) {
        return new SheetView(sheet.getId(), sheet.getToday(), sheet.isArchived(), service.lastSettleBatch(sheet.getId()),
                realToday);
    }

    private final SheetService service;
    private final AccessService access;
    private final SheetParentRepository parents;
    private final SheetCloneService cloner;

    public SheetController(SheetService service, AccessService access, SheetParentRepository parents,
            SheetCloneService cloner) {
        this.cloner = cloner;
        this.service = service;
        this.access = access;
        this.parents = parents;
    }

    /** The ids of the sheet's descendants: the sheets naming it as their parent, theirs, and so on. */
    @GetMapping("/{id}/descendants")
    public java.util.List<String> descendants(@PathVariable String id) {
        return parents.descendants(id);
    }

    /** Load (and, on first use, start) a sheet. */
    @PostMapping("/load")
    public SheetView load(@Valid @RequestBody LoadRequest request) {
        return view(service.load(request.id().trim(), request.user().trim()));
    }

    /** Read the sheet as the store holds it now. */
    @GetMapping("/{id}")
    public SheetView get(@PathVariable String id, jakarta.servlet.http.HttpServletRequest request) {
        Sheet sheet = service.get(id);
        Object real = request.getAttribute(net.officefloor.hq.app.preview.PreviewFilter.REAL_TODAY);
        return view(sheet, real instanceof LocalDate d ? d : sheet.getToday());
    }

    /** Change the sheet's today. */
    @PostMapping("/{id}/today")
    public SheetView setToday(@PathVariable String id, @Valid @RequestBody TodayRequest request) {
        access.requireEditor(id, request.user());
        access.require(id, request.user(), "today");
        return view(service.setToday(id, request.today(), request.user()));
    }

    /** Archive the sheet: only a steward may, and only while it is not archived already. */
    @PostMapping("/{id}/archive")
    public SheetView archive(@PathVariable String id, @Valid @RequestBody UserRequest request) {
        access.requireEditor(id, request.user());
        access.requireSteward(id, request.user(), "Only a steward can archive the sheet");
        return view(service.archive(id, request.user()));
    }

    /** Clone the sheet to another, never used, id: only a steward may. */
    @PostMapping("/{id}/clone")
    public CloneView cloneTo(@PathVariable String id, @Valid @RequestBody CloneRequest request) {
        String to = request.to().trim();
        cloner.cloneTo(id, to, request.user());
        return new CloneView(to);
    }
}
