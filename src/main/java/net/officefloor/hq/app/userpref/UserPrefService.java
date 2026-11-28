package net.officefloor.hq.app.userpref;

import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Each user's locale: en unless they chose another. Not audited. */
@Service
public class UserPrefService {

    public static final String DEFAULT_LOCALE = "en";

    public static final Set<String> LOCALES = Set.of("en", "de");

    private final UserPrefRepository repository;

    public UserPrefService(UserPrefRepository repository) {
        this.repository = repository;
    }

    @Transactional(readOnly = true)
    public String locale(String user) {
        return repository.findById(user).map(UserPref::getLocale).orElse(DEFAULT_LOCALE);
    }

    @Transactional
    public String setLocale(String user, String locale) {
        UserPref pref = repository.findById(user).orElseGet(() -> new UserPref(user, locale));
        pref.setLocale(locale);
        repository.save(pref);
        return locale;
    }
}
