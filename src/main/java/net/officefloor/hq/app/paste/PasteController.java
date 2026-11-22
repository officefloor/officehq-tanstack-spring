package net.officefloor.hq.app.paste;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheet}")
@Validated
public class PasteController {

    /** Who pastes, and the pasted lines of name,amount,date,note. */
    public record PasteRequest(@NotBlank @Size(max = 100) String user, @NotNull @Size(max = 1_000_000) String text) {
    }

    /** How many lines went through. */
    public record PasteResult(int added) {
    }

    private final PasteService service;

    public PasteController(PasteService service) {
        this.service = service;
    }

    /** Adds (or edits a matching DRAFT) and opens a claim per pasted line, or none when any line is refused. */
    @PostMapping("/claims/paste")
    public PasteResult paste(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @RequestBody @Valid PasteRequest request) {
        return new PasteResult(service.paste(sheet, request.user(), request.text()));
    }
}
