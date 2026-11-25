package net.officefloor.hq.app.locale;

import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Keeps each user's locale (en unless chosen). Choosing one writes no audit line. */
@Service
public class UserLocaleService {

    /** The locales a user may choose, in the order they are offered. */
    public static final List<String> LOCALES = List.of("en", "de");

    public static final String DEFAULT = "en";

    private final UserLocaleRepository locales;

    public UserLocaleService(UserLocaleRepository locales) {
        this.locales = locales;
    }

    /** The user's locale: the one they chose, else en. */
    @Transactional(readOnly = true)
    public String localeOf(String user) {
        return locales.findById(user.strip()).map(UserLocale::getLocale).orElse(DEFAULT);
    }

    /** Saves the user's locale; one not offered is refused. */
    @Transactional
    public String choose(String user, String locale) {
        if (!LOCALES.contains(locale)) {
            throw new IllegalArgumentException("unknown locale: " + locale);
        }
        String by = user.strip();
        UserLocale saved = locales.findById(by).orElseGet(() -> new UserLocale(by, locale));
        saved.setLocale(locale);
        locales.save(saved);
        return locale;
    }
}
