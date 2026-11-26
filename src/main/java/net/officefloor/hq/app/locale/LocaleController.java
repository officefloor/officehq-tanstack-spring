package net.officefloor.hq.app.locale;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** A user's locale, which decides how figures are shown to them. */
@RestController
@RequestMapping("/api/users/{user}/locale")
public class LocaleController {

    public record LocaleRequest(@NotBlank @Pattern(regexp = "en|de") String locale) {
    }

    public record LocaleView(String locale) {
    }

    private final LocaleService service;

    public LocaleController(LocaleService service) {
        this.service = service;
    }

    @GetMapping
    public LocaleView get(@PathVariable String user) {
        return new LocaleView(service.get(user));
    }

    @PutMapping
    public LocaleView set(@PathVariable String user, @Valid @RequestBody LocaleRequest request) {
        return new LocaleView(service.set(user, request.locale()));
    }
}
