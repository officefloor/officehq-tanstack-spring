package net.officefloor.hq.app.user;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** A user's locale: read and chosen by the user themselves. */
@RestController
@RequestMapping("/api/users/{user}/locale")
public class UserLocaleController {

    public record LocaleRequest(@NotBlank @Size(max = 10) String locale) {
    }

    public record LocaleView(String locale) {
    }

    private final UserLocaleService service;

    public UserLocaleController(UserLocaleService service) {
        this.service = service;
    }

    @GetMapping
    public LocaleView get(@PathVariable String user) {
        return new LocaleView(service.localeOf(user.trim()));
    }

    @PutMapping
    public LocaleView set(@PathVariable String user, @Valid @RequestBody LocaleRequest request) {
        return new LocaleView(service.setLocale(user.trim(), request.locale().trim()));
    }
}
