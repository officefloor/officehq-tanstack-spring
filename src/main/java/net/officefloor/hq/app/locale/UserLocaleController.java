package net.officefloor.hq.app.locale;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/users/{user}/locale")
@Validated
public class UserLocaleController {

    /** A user's locale: one of the locales the screen can show figures in. */
    public record LocaleView(@NotNull @Pattern(regexp = "en|de") String locale) {
    }

    private final UserLocaleService service;

    public UserLocaleController(UserLocaleService service) {
        this.service = service;
    }

    @GetMapping
    public LocaleView get(@PathVariable @NotBlank @Size(max = 100) String user) {
        return new LocaleView(service.locale(user));
    }

    @PutMapping
    public LocaleView save(@PathVariable @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid LocaleView request) {
        return new LocaleView(service.save(user, request.locale()));
    }
}
