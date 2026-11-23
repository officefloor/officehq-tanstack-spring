package net.officefloor.hq.app.history;

import jakarta.servlet.http.HttpServletRequest;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Optional;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * The as-of date of the screen making the current request, sent in the {@value #HEADER} header
 * (yyyy-MM-dd). While a screen has one set, every read shows the sheet as it stood at the end of
 * that date ({@link HistoryService}), the date standing in for the sheet's today, and every change
 * is refused ({@link AsOfGuard}). It belongs to the one screen: other users are unaffected.
 */
@Component
public class AsOf {

    public static final String HEADER = "X-As-Of";

    /** The current request's as-of date; empty when none is set (the sheet is shown as it is now). */
    public Optional<LocalDate> date() {
        if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs)) {
            return Optional.empty();
        }
        return of(attrs.getRequest());
    }

    static Optional<LocalDate> of(HttpServletRequest request) {
        String raw = request.getHeader(HEADER);
        if (raw == null || raw.isBlank()) {
            return Optional.empty();
        }
        try {
            return Optional.of(LocalDate.parse(raw.trim()));
        } catch (DateTimeParseException e) {
            return Optional.empty();
        }
    }
}
