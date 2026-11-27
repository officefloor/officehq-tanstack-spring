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
@RequestMapping("/api/sheets/{sheet}/paste-claims")
@Validated
public class PasteController {

    /** The paste box: lines of name,amount,date,note, and who pastes them. */
    public record PasteForm(@NotNull @Size(max = 1_000_000) String text, @NotBlank @Size(max = 100) String by) {
    }

    /** What a paste did: how many claims it added. */
    public record PasteResult(int added) {
    }

    private final PasteService service;

    public PasteController(PasteService service) {
        this.service = service;
    }

    @PostMapping
    public PasteResult paste(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @Valid @RequestBody PasteForm body) {
        return new PasteResult(service.paste(sheet.trim(), body.text(), body.by().trim()));
    }
}
