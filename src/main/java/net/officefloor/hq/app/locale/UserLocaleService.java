package net.officefloor.hq.app.locale;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Each user's locale: how the screen shows them figures. 'en' unless they chose otherwise; saved
 * per user, across sheets. Choosing a locale writes no audit line.
 */
@Service
public class UserLocaleService {

    public static final String DEFAULT = "en";

    private final UserLocaleRepository locales;

    public UserLocaleService(UserLocaleRepository locales) {
        this.locales = locales;
    }

    @Transactional(readOnly = true)
    public String locale(String user) {
        return locales.findById(user.strip()).map(UserLocale::getLocale).orElse(DEFAULT);
    }

    @Transactional
    public String save(String user, String locale) {
        String name = user.strip();
        UserLocale row = locales.findById(name).orElseGet(() -> new UserLocale(name, locale));
        row.setLocale(locale);
        locales.saveAndFlush(row);
        return locale;
    }
}
