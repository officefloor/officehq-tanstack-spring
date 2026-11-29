package net.officefloor.hq.app.sheet;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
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

    public record SheetView(String id) {
        static SheetView of(Sheet sheet) {
            return new SheetView(sheet.getId());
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
}
