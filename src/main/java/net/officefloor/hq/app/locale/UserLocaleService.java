package net.officefloor.hq.app.locale;

import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Each user's locale: 'en' unless they chose another. A display preference, so never audited. */
@Service
public class UserLocaleService {

    public static final String DEFAULT = "en";
    public static final Set<String> LOCALES = Set.of("en", "de");

    private final UserLocaleRepository locales;

    public UserLocaleService(UserLocaleRepository locales) {
        this.locales = locales;
    }

    /** The user's locale. */
    @Transactional(readOnly = true)
    public String localeOf(String user) {
        return locales.findById(user).map(UserLocale::getLocale).orElse(DEFAULT);
    }

    /** Save the user's locale. 400 for a locale the app does not know. */
    @Transactional
    public String setLocale(String user, String locale) {
        if (!LOCALES.contains(locale)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown locale");
        }
        locales.findById(user).ifPresentOrElse(
                l -> l.setLocale(locale),
                () -> locales.save(new UserLocale(user, locale)));
        return locale;
    }
}
