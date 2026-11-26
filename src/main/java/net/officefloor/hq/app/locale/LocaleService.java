package net.officefloor.hq.app.locale;

import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Each user's locale: en unless they chose another. Not a change to any sheet, so nothing is audited. */
@Service
public class LocaleService {

    public static final String DEFAULT = "en";
    public static final List<String> LOCALES = List.of("en", "de");

    private final UserLocaleRepository repository;

    public LocaleService(UserLocaleRepository repository) {
        this.repository = repository;
    }

    @Transactional(readOnly = true)
    public String get(String user) {
        return repository.findById(user.trim()).map(UserLocale::getLocale).orElse(DEFAULT);
    }

    @Transactional
    public String set(String user, String locale) {
        String name = user.trim();
        UserLocale row = repository.findById(name).orElseGet(() -> new UserLocale(name, locale));
        row.setLocale(locale);
        repository.save(row);
        return locale;
    }
}
