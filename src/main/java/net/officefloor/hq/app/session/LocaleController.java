package net.officefloor.hq.app.session;

import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The signed-in user's locale: read it ('en' unless chosen) and save it. No audit record. */
@RestController
@RequestMapping("/api/session/locale")
public class LocaleController {

    static final String DEFAULT = "en";

    private final CurrentUser currentUser;
    private final UserLocaleRepository locales;

    public LocaleController(CurrentUser currentUser, UserLocaleRepository locales) {
        this.currentUser = currentUser;
        this.locales = locales;
    }

    @GetMapping
    public LocaleView get(HttpSession session) {
        String user = currentUser.require(session);
        return new LocaleView(locales.findById(user).map(UserLocale::getLocale).orElse(DEFAULT));
    }

    @PutMapping
    @Transactional
    public LocaleView save(@Valid @RequestBody LocaleRequest request, HttpSession session) {
        String user = currentUser.require(session);
        UserLocale saved = locales.findById(user).orElseGet(() -> new UserLocale(user, request.locale()));
        saved.setLocale(request.locale());
        locales.save(saved);
        return new LocaleView(saved.getLocale());
    }
}
