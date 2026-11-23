package net.officefloor.hq.app.sheet;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets")
public class SheetController {

    public record LoadRequest(
            @NotBlank @Size(max = 200) String id,
            @NotBlank @Size(max = 200) String user) {
    }

    public record TodayRequest(
            @NotBlank @Size(max = 200) String user,
            @NotNull LocalDate today) {
    }

    /** A sheet as the screen sees it; {@code today} is ISO yyyy-MM-dd. */
    public record SheetView(String id, LocalDate today, boolean archived) {
        static SheetView of(Sheet sheet) {
            return new SheetView(sheet.getId(), sheet.getToday(), sheet.isArchived());
        }
    }

    private final SheetService service;

    public SheetController(SheetService service) {
        this.service = service;
    }

    /** Load (or start) the sheet with the given id. */
    @PostMapping("/load")
    public SheetView load(@Valid @RequestBody LoadRequest request) {
        return SheetView.of(service.load(request.id().trim(), request.user().trim()));
    }

    /** Read the sheet as the store holds it now. */
    @GetMapping("/{id}")
    public SheetView get(@PathVariable String id, @RequestParam String user) {
        return SheetView.of(service.load(id.trim(), user.trim()));
    }

    public record ArchiveRequest(@NotBlank @Size(max = 200) String user) {
    }

    /** Archive the sheet (a steward only). */
    @PostMapping("/{id}/archive")
    public SheetView archive(@PathVariable String id, @Valid @RequestBody ArchiveRequest request) {
        return SheetView.of(service.archive(id.trim(), request.user().trim()));
    }

    /** Change the sheet's today. */
    @PostMapping("/{id}/today")
    public SheetView setToday(@PathVariable String id, @Valid @RequestBody TodayRequest request) {
        return SheetView.of(service.setToday(id.trim(), request.user().trim(), request.today()));
    }
}
