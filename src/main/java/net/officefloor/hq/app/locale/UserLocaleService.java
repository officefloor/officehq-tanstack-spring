package net.officefloor.hq.app.locale;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Each user's locale on a sheet. It only changes how figures are shown to that user, so it is
 *  never audited, and any signed-in user may choose their own. */
@Service
public class UserLocaleService {

    private final UserLocaleRepository locales;

    public UserLocaleService(UserLocaleRepository locales) {
        this.locales = locales;
    }

    /** The user's locale on the sheet: {@link Locales#DEFAULT} unless they chose one. */
    @Transactional(readOnly = true)
    public String localeOf(String sheetId, String user) {
        return locales.findBySheetIdAndUserName(sheetId, user).map(UserLocale::getLocale).orElse(Locales.DEFAULT);
    }

    /** Save the user's locale on the sheet; an unknown locale is refused. */
    @Transactional
    public String set(String sheetId, String user, String locale) {
        if (!Locales.ALL.contains(locale)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown locale");
        }
        UserLocale row = locales.findBySheetIdAndUserName(sheetId, user)
                .orElseGet(() -> new UserLocale(sheetId, user, locale));
        row.setLocale(locale);
        locales.saveAndFlush(row);
        return locale;
    }
}
