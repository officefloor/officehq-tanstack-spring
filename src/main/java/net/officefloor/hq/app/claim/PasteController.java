package net.officefloor.hq.app.claim;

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
@RequestMapping("/api/sheets/{sheetId}")
public class PasteController {

    /** Pasted lines of name,amount,date,note. */
    public record PasteRequest(@NotBlank @Size(max = 200) String user, @NotNull @Size(max = 1_000_000) String text) {
    }

    /** How many lines went through (each added or updated, and opened). */
    public record PasteResult(int added) {
    }

    private final PasteService service;

    public PasteController(PasteService service) {
        this.service = service;
    }

    /** Add (or update a matching DRAFT) and open a claim per pasted line, all or none. */
    @PostMapping("/claims/paste")
    public PasteResult paste(@PathVariable String sheetId, @Valid @RequestBody PasteRequest request) {
        return new PasteResult(service.paste(sheetId.trim(), request.user().trim(), request.text()));
    }
}
