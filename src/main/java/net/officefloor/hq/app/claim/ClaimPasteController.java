package net.officefloor.hq.app.claim;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheetId}/claims/paste")
public class ClaimPasteController {

    /** A paste, made by the signed-in user: lines of name,amount,date,note. */
    public record PasteRequest(@NotBlank @Size(max = 200) String user, @Size(max = 200_000) String text) {
    }

    /** How many pasted lines went through (each claim added or updated, and opened). */
    public record PasteResult(int added) {
    }

    private final ClaimPasteService service;

    public ClaimPasteController(ClaimPasteService service) {
        this.service = service;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PasteResult paste(@PathVariable String sheetId, @Valid @RequestBody PasteRequest request) {
        return new PasteResult(service.paste(sheetId.trim(), request.user(), request.text()));
    }
}
