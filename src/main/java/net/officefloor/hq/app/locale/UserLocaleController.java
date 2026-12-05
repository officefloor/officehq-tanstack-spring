package net.officefloor.hq.app.locale;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The signed-in user's (X-User header) locale. */
@RestController
@RequestMapping("/api/user/locale")
@Validated
public class UserLocaleController {

    /** The locale to save. */
    public record LocaleRequest(@NotBlank String locale) {
    }

    /** The user's locale. */
    public record LocaleState(String locale) {
    }

    private final UserLocaleService service;

    public UserLocaleController(UserLocaleService service) {
        this.service = service;
    }

    @GetMapping
    public LocaleState get(@RequestHeader(name = "X-User", defaultValue = "") String user) {
        return new LocaleState(service.localeOf(userOf(user)));
    }

    @PutMapping
    public LocaleState put(
            @RequestHeader(name = "X-User", defaultValue = "") String user,
            @RequestBody @Valid LocaleRequest request) {
        return new LocaleState(service.setLocale(userOf(user), request.locale().trim()));
    }

    private static String userOf(String user) {
        return user.isBlank() ? "?" : user.trim();
    }
}
