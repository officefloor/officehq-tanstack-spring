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
 * The preview date: a read carrying {@value #HEADER} (a date, yyyy-mm-dd) is one user's screen shown as
 * if the sheet's today were that date, over the sheet's current records (see
 * {@link AsOfRunner#preview}). Only reads are previewed: every change goes through as usual, on the
 * sheet's real today. An as-of view ({@link AsOfFilter#HEADER}) takes precedence.
 */
@Component
public class PreviewFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-Preview";
    private static final String PREFIX = "/api/sheets/";

    private final AsOfRunner runner;

    public PreviewFilter(AsOfRunner runner) {
        this.runner = runner;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String header = request.getHeader(HEADER);
        String asOf = request.getHeader(AsOfFilter.HEADER);
        return header == null || header.isBlank() || (asOf != null && !asOf.isBlank())
                || !"GET".equalsIgnoreCase(request.getMethod()) || !path(request).startsWith(PREFIX);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        LocalDate date;
        try {
            date = LocalDate.parse(request.getHeader(HEADER).trim());
        } catch (DateTimeParseException e) {
            response.sendError(HttpStatus.BAD_REQUEST.value(), "the preview date must be a date");
            return;
        }
        String rest = path(request).substring(PREFIX.length());
        int slash = rest.indexOf('/');
        String sheetId = URLDecoder.decode(slash < 0 ? rest : rest.substring(0, slash), StandardCharsets.UTF_8).trim();
        Optional<Exception> failed = runner.preview(sheetId, date, () -> {
            try {
                chain.doFilter(request, response);
                return Optional.<Exception>empty();
            } catch (IOException | ServletException e) {
                return Optional.<Exception>of(e);
            }
        }).orElse(null);
        if (failed == null) {
            chain.doFilter(request, response); // no such sheet: nothing to preview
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
