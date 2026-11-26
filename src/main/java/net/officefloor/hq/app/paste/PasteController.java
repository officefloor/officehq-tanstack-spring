package net.officefloor.hq.app.paste;

import net.officefloor.hq.app.access.AccessService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheetId}/paste-claims")
public class PasteController {

    /** The pasted lines, and who pastes them. */
    public record PasteRequest(@NotNull @Size(max = 1_000_000) String text, @NotBlank @Size(max = 200) String user) {
    }

    /** How many lines of the paste went through (each added or updated, then opened). */
    public record PasteView(int added) {
    }

    private final PasteService service;
    private final AccessService access;

    public PasteController(PasteService service, AccessService access) {
        this.service = service;
        this.access = access;
    }

    @PostMapping
    public PasteView paste(@PathVariable String sheetId, @Valid @RequestBody PasteRequest request) {
        access.requireEditor(sheetId, request.user());
        return new PasteView(service.paste(sheetId, request.text(), request.user()));
    }
}
