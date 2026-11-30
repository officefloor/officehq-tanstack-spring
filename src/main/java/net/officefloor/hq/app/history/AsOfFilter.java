package net.officefloor.hq.app.history;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * The as-of view of a signed-in user's screen. A request carrying an as-of date ({@value #HEADER},
 * YYYY-MM-DD) reads the sheet as it stood at the end of that date (see {@link SheetAsOf}); every change
 * it asks for is refused (forbidden), writing nothing. Loading the sheet is not a change: the sheet
 * controller answers it as of the date itself, and so does the consolidated controller its figures
 * (every sheet of the tree, each as it stood at the end of the date), and the pool controller its pools
 * (with each member's cut at the end of every period ended by then).
 */
@Component
public class AsOfFilter extends OncePerRequestFilter {

    /** The request header carrying the as-of date. */
    public static final String HEADER = "X-As-Of";

    private static final Pattern SHEET_PATH = Pattern.compile("^/api/sheets/([^/]+)(/.*)?$");

    private final SheetAsOf sheetAsOf;

    public AsOfFilter(SheetAsOf sheetAsOf) {
        this.sheetAsOf = sheetAsOf;
    }

    /** The as-of date a request carries; null when none (or not a date). */
    public static LocalDate asOf(String header) {
        if (header == null || header.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(header.trim());
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith(request.getContextPath() + "/api/sheets/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        LocalDate asOf = asOf(request.getHeader(HEADER));
        Matcher path = SHEET_PATH.matcher(request.getRequestURI().substring(request.getContextPath().length()));
        if (asOf == null || !path.matches()) {
            chain.doFilter(request, response);
            return;
        }
        String sheetId = URLDecoder.decode(path.group(1), StandardCharsets.UTF_8).trim();
        String rest = path.group(2) == null ? "" : path.group(2);
        if ("POST".equals(request.getMethod()) && "/load".equals(rest)) {
            chain.doFilter(request, response); // answered as of the date by the sheet controller
            return;
        }
        if ("GET".equals(request.getMethod()) && "/consolidated".equals(rest)) {
            chain.doFilter(request, response); // answered as of the date over the whole tree by the consolidated controller
            return;
        }
        if ("GET".equals(request.getMethod()) && "/pools".equals(rest)) {
            chain.doFilter(request, response); // answered as of the date, with the cut history then, by the pool controller
            return;
        }
        if (!"GET".equals(request.getMethod())) {
            response.sendError(HttpStatus.FORBIDDEN.value(), "Nothing may be changed while viewing as of " + asOf);
            return;
        }
        try {
            synchronized (SheetAsOf.lockFor(sheetId)) {
                sheetAsOf.atEndOf(sheetId, asOf, then -> {
                    try {
                        chain.doFilter(request, response);
                    } catch (IOException e) {
                        throw new UncheckedIOException(e);
                    } catch (ServletException e) {
                        throw new IllegalStateException(e);
                    }
                    return null;
                });
            }
        } catch (UncheckedIOException e) {
            throw e.getCause();
        }
    }
}
