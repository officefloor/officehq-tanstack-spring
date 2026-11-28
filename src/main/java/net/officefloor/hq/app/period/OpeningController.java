package net.officefloor.hq.app.period;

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
@RequestMapping("/api/sheets/{sheet}/openings")
@Validated
public class OpeningController {

    /** The opening balances paste: lines of name,period,amount, and who pastes them. */
    public record PasteForm(@NotNull @Size(max = 1_000_000) String text, @NotBlank @Size(max = 100) String by) {
    }

    private final OpeningService service;

    public OpeningController(OpeningService service) {
        this.service = service;
    }

    @PostMapping
    public OpeningService.Result paste(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @Valid @RequestBody PasteForm body) {
        return service.paste(sheet.trim(), body.text(), body.by().trim());
    }
}
