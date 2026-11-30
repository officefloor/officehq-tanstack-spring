package net.officefloor.hq.app.user;

import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Each user's locale; 'en' unless they chose another. Not audited. */
@Service
public class UserLocaleService {

    /** The locale every user has until they choose another. */
    public static final String DEFAULT = "en";

    /** The locales a user may choose. */
    public static final Set<String> LOCALES = Set.of("en", "de");

    private final UserLocaleRepository repository;

    public UserLocaleService(UserLocaleRepository repository) {
        this.repository = repository;
    }

    @Transactional(readOnly = true)
    public String localeOf(String user) {
        return repository.findById(user).map(UserLocale::getLocale).orElse(DEFAULT);
    }

    @Transactional
    public String setLocale(String user, String locale) {
        if (!LOCALES.contains(locale)) {
            throw new InvalidLocaleException(locale);
        }
        UserLocale saved = repository.findById(user).orElseGet(() -> new UserLocale(user, locale));
        saved.setLocale(locale);
        repository.save(saved);
        return locale;
    }
}
