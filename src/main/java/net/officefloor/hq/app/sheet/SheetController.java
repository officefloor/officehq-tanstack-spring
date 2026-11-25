package net.officefloor.hq.app.sheet;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Load a sheet by its id; an id never used before starts an empty sheet. */
@RestController
@RequestMapping("/api/sheets")
public class SheetController {

    public record LoadSheet(
            @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String id,
            @NotBlank @Size(max = 100) String user) {}

    public record SheetView(String id) {}

    private final SheetService service;

    public SheetController(SheetService service) {
        this.service = service;
    }

    @PostMapping("/load")
    public SheetView load(@Valid @RequestBody LoadSheet request) {
        return new SheetView(service.load(request.id(), request.user().trim()).getId());
    }
}
