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
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * The preview date of a signed-in user's screen. A read (GET) carrying a preview date ({@value #HEADER},
 * YYYY-MM-DD) is answered over the sheet's current records as if its today were that date (see
 * {@link SheetPreview}), so every figure it reports is worked out on that date. Everything else — every
 * change, and loading the sheet (which answers the sheet's real today) — passes through untouched and
 * uses the sheet's real today. Under an as-of view (see {@link AsOfFilter}) the as-of date rules instead.
 */
@Component
public class PreviewFilter extends OncePerRequestFilter {

    /** The request header carrying the preview date. */
    public static final String HEADER = "X-Preview";

    private static final Pattern SHEET_PATH = Pattern.compile("^/api/sheets/([^/]+)(/.*)?$");

    private final SheetPreview preview;

    public PreviewFilter(SheetPreview preview) {
        this.preview = preview;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !"GET".equals(request.getMethod())
                || !request.getRequestURI().startsWith(request.getContextPath() + "/api/sheets/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        LocalDate date = AsOfFilter.asOf(request.getHeader(HEADER));
        Matcher path = SHEET_PATH.matcher(request.getRequestURI().substring(request.getContextPath().length()));
        if (date == null || AsOfFilter.asOf(request.getHeader(AsOfFilter.HEADER)) != null || !path.matches()) {
            chain.doFilter(request, response);
            return;
        }
        String sheetId = URLDecoder.decode(path.group(1), StandardCharsets.UTF_8).trim();
        try {
            previewed(request, response, chain, sheetId, date);
        } catch (UncheckedIOException e) {
            throw e.getCause();
        }
    }

    private void previewed(HttpServletRequest request, HttpServletResponse response, FilterChain chain,
            String sheetId, LocalDate date) {
        preview.on(sheetId, date, () -> {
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
}
