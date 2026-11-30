package net.officefloor.hq.app.sheet;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets")
public class SheetController {

    public record LoadRequest(@NotBlank @Size(max = 200) String user) {
    }

    public record TodayRequest(@NotBlank @Size(max = 200) String user, @NotNull LocalDate today) {
    }

    public record ArchiveRequest(@NotBlank @Size(max = 200) String user) {
    }

    public record SheetView(String id, LocalDate today, boolean archived) {
        static SheetView of(Sheet sheet) {
            return new SheetView(sheet.getId(), sheet.getToday(), sheet.isArchived());
        }
    }

    private final SheetService service;

    public SheetController(SheetService service) {
        this.service = service;
    }

    /** Load (and, the first time, start) the sheet with this id. */
    @PostMapping("/{id}/load")
    public SheetView load(@PathVariable String id, @Valid @RequestBody LoadRequest request) {
        return SheetView.of(service.load(id.trim(), request.user().trim()));
    }

    /** Change the sheet's today. */
    @PostMapping("/{id}/today")
    public SheetView setToday(@PathVariable String id, @Valid @RequestBody TodayRequest request) {
        return SheetView.of(service.setToday(id.trim(), request.user().trim(), request.today()));
    }

    /** Archive the sheet (a steward only): every change to it is refused from then on. */
    @PostMapping("/{id}/archive")
    public SheetView archive(@PathVariable String id, @Valid @RequestBody ArchiveRequest request) {
        return SheetView.of(service.archive(id.trim(), request.user().trim()));
    }
}
