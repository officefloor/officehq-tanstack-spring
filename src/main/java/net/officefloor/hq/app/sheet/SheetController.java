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

    public record UserRequest(@NotBlank @Size(max = 200) String user) {
    }

    /** The sheet as the screen shows it; {@code lastSettleBatch} the number of its last bulk settle batch, null when none. */
    public record SheetView(String id, LocalDate today, boolean archived, Long lastSettleBatch) {
    }

    private SheetView view(Sheet sheet) {
        return new SheetView(sheet.getId(), sheet.getToday(), sheet.isArchived(), service.lastSettleBatch(sheet.getId()));
    }

    private final SheetService service;
    private final AccessService access;

    public SheetController(SheetService service, AccessService access) {
        this.service = service;
        this.access = access;
    }

    /** Load (and, on first use, start) a sheet. */
    @PostMapping("/load")
    public SheetView load(@Valid @RequestBody LoadRequest request) {
        return view(service.load(request.id().trim(), request.user().trim()));
    }

    /** Read the sheet as the store holds it now. */
    @GetMapping("/{id}")
    public SheetView get(@PathVariable String id) {
        return view(service.get(id));
    }

    /** Change the sheet's today. */
    @PostMapping("/{id}/today")
    public SheetView setToday(@PathVariable String id, @Valid @RequestBody TodayRequest request) {
        access.requireEditor(id, request.user());
        return view(service.setToday(id, request.today(), request.user()));
    }

    /** Archive the sheet: only a steward may, and only while it is not archived already. */
    @PostMapping("/{id}/archive")
    public SheetView archive(@PathVariable String id, @Valid @RequestBody UserRequest request) {
        access.requireEditor(id, request.user());
        access.requireSteward(id, request.user(), "Only a steward can archive the sheet");
        return view(service.archive(id, request.user()));
    }
}
