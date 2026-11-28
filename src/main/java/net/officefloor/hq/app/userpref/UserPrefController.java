package net.officefloor.hq.app.userpref;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** A user's own preferences, kept per user (not per sheet). */
@RestController
@RequestMapping("/api/users/{user}/locale")
@Validated
public class UserPrefController {

    public record LocaleView(String locale) {
    }

    public record LocaleForm(@NotBlank @Size(max = 10) String locale) {
    }

    private final UserPrefService service;

    public UserPrefController(UserPrefService service) {
        this.service = service;
    }

    @GetMapping
    public LocaleView get(@PathVariable @NotBlank @Size(max = 100) String user) {
        return new LocaleView(service.locale(user.trim()));
    }

    @PutMapping
    public LocaleView set(@PathVariable @NotBlank @Size(max = 100) String user,
            @Valid @RequestBody LocaleForm body) {
        String locale = body.locale().trim();
        if (!UserPrefService.LOCALES.contains(locale)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "unknown locale");
        }
        return new LocaleView(service.setLocale(user.trim(), locale));
    }
}
