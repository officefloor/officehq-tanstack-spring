package net.officefloor.hq.app.asof;

import jakarta.servlet.http.HttpServletRequest;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The as-of date a screen is set to. It belongs to the signed-in user's screen, not to the sheet: the screen sends it
 * with every request it makes, in the {@value #HEADER} header (YYYY-MM-DD), and other users are unaffected.
 */
public final class AsOf {

    public static final String HEADER = "X-As-Of";

    static final Pattern SHEET_PATH = Pattern.compile("^/api/sheets/([^/]+)(/.*)?$");

    private AsOf() {}

    /** The as-of date the request was made with, if any (a value that is not a date is no as-of date). */
    public static Optional<LocalDate> of(HttpServletRequest request) {
        String value = request.getHeader(HEADER);
        if (value == null || value.isBlank()) return Optional.empty();
        try {
            return Optional.of(LocalDate.parse(value.trim()));
        } catch (DateTimeParseException e) {
            return Optional.empty();
        }
    }

    /** The path of the request within the app, matched against {@code /api/sheets/<id>/...}. */
    static Matcher sheetPath(HttpServletRequest request) {
        return SHEET_PATH.matcher(request.getRequestURI().substring(request.getContextPath().length()));
    }
}
