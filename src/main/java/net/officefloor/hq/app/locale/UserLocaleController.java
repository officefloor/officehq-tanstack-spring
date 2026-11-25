package net.officefloor.hq.app.locale;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** A user's locale (en unless chosen): read it, or choose one. Kept per user, across sheets. */
@RestController
@RequestMapping("/api/users/{user}/locale")
public class UserLocaleController {

    public record LocaleForm(@NotBlank String locale) {}

    public record LocaleView(String locale) {}

    private final UserLocaleService service;

    public UserLocaleController(UserLocaleService service) {
        this.service = service;
    }

    @GetMapping
    public LocaleView get(@PathVariable String user) {
        return new LocaleView(service.localeOf(user));
    }

    @PutMapping
    public LocaleView choose(@PathVariable String user, @Valid @RequestBody LocaleForm form) {
        return new LocaleView(service.choose(user, form.locale()));
    }

    /** A locale not offered is refused (400). */
    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public void unknownLocale() {}
}
