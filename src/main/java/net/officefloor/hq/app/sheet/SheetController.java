package net.officefloor.hq.app.sheet;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets")
public class SheetController {

    public record LoadRequest(
            @NotBlank @Size(max = 200) String id,
            @NotBlank @Size(max = 200) String user) {
    }

    public record SheetView(String id) {
    }

    private final SheetService service;

    public SheetController(SheetService service) {
        this.service = service;
    }

    /** Load (or start) the sheet with the given id. */
    @PostMapping("/load")
    public SheetView load(@Valid @RequestBody LoadRequest request) {
        Sheet sheet = service.load(request.id().trim(), request.user().trim());
        return new SheetView(sheet.getId());
    }
}
