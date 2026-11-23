package net.officefloor.hq.app.locale;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheetId}/locale")
public class UserLocaleController {

    public record LocaleRequest(@NotBlank @Size(max = 200) String user, @NotBlank @Size(max = 8) String locale) {
    }

    public record LocaleView(String locale) {
    }

    private final UserLocaleService service;

    public UserLocaleController(UserLocaleService service) {
        this.service = service;
    }

    /** The signed-in user's locale on the sheet ('en' unless chosen). */
    @GetMapping
    public LocaleView get(@PathVariable String sheetId, @RequestParam String user) {
        return new LocaleView(service.localeOf(sheetId.trim(), user.trim()));
    }

    /** Choose the user's locale on the sheet. */
    @PutMapping
    public LocaleView set(@PathVariable String sheetId, @Valid @RequestBody LocaleRequest request) {
        return new LocaleView(service.set(sheetId.trim(), request.user().trim(), request.locale().trim()));
    }
}
