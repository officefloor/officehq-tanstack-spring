package net.officefloor.hq.app.session;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The signed-in user's locale: 'en' unless chosen, saved per user. Not audited. */
@RestController
@Validated
@RequestMapping("/api/session/locale")
public class UserLocaleController {

    public static final String DEFAULT = "en";

    public record LocaleView(String locale) {}

    public record LocaleRequest(@NotNull @Pattern(regexp = "en|de") String locale) {}

    private final UserLocaleRepository repository;

    public UserLocaleController(UserLocaleRepository repository) {
        this.repository = repository;
    }

    @GetMapping
    @Transactional(readOnly = true)
    public LocaleView get(@RequestHeader("X-User") @NotBlank @Size(max = 100) String user) {
        return new LocaleView(
                repository.findById(user.trim()).map(UserLocale::getLocale).orElse(DEFAULT));
    }

    @PutMapping
    @Transactional
    public LocaleView set(
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid LocaleRequest body) {
        String name = user.trim();
        UserLocale row = repository.findById(name).orElseGet(() -> new UserLocale(name, body.locale()));
        row.setLocale(body.locale());
        repository.save(row);
        return new LocaleView(row.getLocale());
    }
}
