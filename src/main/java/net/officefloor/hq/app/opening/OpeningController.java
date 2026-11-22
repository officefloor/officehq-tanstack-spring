package net.officefloor.hq.app.opening;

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
public class OpeningController {

    /** Who pastes, and the lines of name,period,amount. */
    public record OpeningRequest(@NotBlank @Size(max = 100) String user, @NotNull @Size(max = 1_000_000) String text) {
    }

    /** How many lines went through. */
    public record Result(int set) {
    }

    private final OpeningService service;

    public OpeningController(OpeningService service) {
        this.service = service;
    }

    /** Adds each line's opening balance, or none when any line is refused. */
    @PostMapping("/openings/import")
    public Result paste(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @RequestBody @Valid OpeningRequest request) {
        return new Result(service.paste(sheet, request.user(), request.text()));
    }
}
