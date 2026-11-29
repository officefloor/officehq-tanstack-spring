package net.officefloor.hq.app.session;

import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Each user's display locale, saved per user (not per sheet). Display only: no audit record. */
@Service
public class UserLocaleService {

    public static final String DEFAULT = "en";

    public static final Set<String> LOCALES = Set.of("en", "de");

    private final UserLocaleRepository repository;

    public UserLocaleService(UserLocaleRepository repository) {
        this.repository = repository;
    }

    /** The user's locale; en unless they chose another. */
    @Transactional(readOnly = true)
    public String of(String user) {
        if (user == null) return DEFAULT;
        return repository.findById(user).map(UserLocale::getLocale).orElse(DEFAULT);
    }

    @Transactional
    public String set(String user, String locale) {
        UserLocale saved = repository.findById(user).orElseGet(() -> new UserLocale(user, locale));
        saved.setLocale(locale);
        repository.save(saved);
        return locale;
    }
}
