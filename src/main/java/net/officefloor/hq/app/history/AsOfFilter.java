package net.officefloor.hq.app.history;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * The as-of view: a request carrying {@value #HEADER} (a date, yyyy-mm-dd) is one user's screen shown
 * as the sheet stood at the end of that date. Every read of the sheet is answered from its state then
 * (see {@link HistoryService#tablesAsOf}), the date standing in for the sheet's today: the sheet's rows
 * are put in place of its live ones within a transaction that is always rolled back, so every figure
 * the app works out reads as it would have then, and nothing is stored or audited. Every change
 * (anything but a read, or loading the sheet) is refused while the as-of date is set.
 */
@Component
public class AsOfFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-As-Of";
    private static final String PREFIX = "/api/sheets/";

    private final AsOfRunner runner;

    public AsOfFilter(AsOfRunner runner) {
        this.runner = runner;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String header = request.getHeader(HEADER);
        return header == null || header.isBlank() || !path(request).startsWith(PREFIX);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        LocalDate asOf;
        try {
            asOf = LocalDate.parse(request.getHeader(HEADER).trim());
        } catch (DateTimeParseException e) {
            response.sendError(HttpStatus.BAD_REQUEST.value(), "the as-of date must be a date");
            return;
        }
        String rest = path(request).substring(PREFIX.length());
        int slash = rest.indexOf('/');
        String sheetId = URLDecoder.decode(slash < 0 ? rest : rest.substring(0, slash), StandardCharsets.UTF_8).trim();
        String after = slash < 0 ? "" : rest.substring(slash);
        if (!"GET".equalsIgnoreCase(request.getMethod())) {
            if ("POST".equalsIgnoreCase(request.getMethod()) && after.equals("/load")) {
                chain.doFilter(request, response); // loading a sheet changes nothing on it
                return;
            }
            response.sendError(HttpStatus.CONFLICT.value(), "the sheet is shown as of a date: nothing can be changed");
            return;
        }
        Optional<Exception> failed = runner.run(sheetId, asOf, () -> {
            try {
                chain.doFilter(request, response);
                return Optional.<Exception>empty();
            } catch (IOException | ServletException e) {
                return Optional.<Exception>of(e);
            }
        }).orElse(null);
        if (failed == null) {
            chain.doFilter(request, response); // no such sheet: nothing to show as of a date
            return;
        }
        if (failed.isPresent()) {
            if (failed.get() instanceof IOException io) {
                throw io;
            }
            throw (ServletException) failed.get();
        }
    }

    private static String path(HttpServletRequest request) {
        String uri = request.getRequestURI();
        String context = request.getContextPath();
        return context != null && uri.startsWith(context) ? uri.substring(context.length()) : uri;
    }
}
