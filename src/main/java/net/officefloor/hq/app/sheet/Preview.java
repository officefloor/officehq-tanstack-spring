package net.officefloor.hq.app.sheet;

import jakarta.servlet.http.HttpServletRequest;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Optional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * The preview date of the screen making the current request, sent in the {@value #HEADER} header
 * (yyyy-MM-dd). While a screen has one set, every read it makes shows the sheet's current records
 * as if the sheet's today were that date ({@link Sheet#getToday()}): overdue, late charges, holds,
 * deferrals, retirements, the grade and rate in force. A change is never previewed: it uses the
 * sheet's real today, so nothing a change of today does (snapshots, scores, auto-closing) happens.
 * It belongs to the one screen: other users are unaffected.
 */
public final class Preview {

    public static final String HEADER = "X-Preview";

    private Preview() {
    }

    /** The current request's preview date: present only on a read whose screen has one set. */
    public static Optional<LocalDate> date() {
        if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs)) {
            return Optional.empty();
        }
        HttpServletRequest request = attrs.getRequest();
        String method = request.getMethod();
        if (!"GET".equals(method) && !"HEAD".equals(method)) {
            return Optional.empty();
        }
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

    /** The date the current request takes as the sheet's today, given the sheet's real one. */
    public static LocalDate over(LocalDate today) {
        return date().orElse(today);
    }
}
