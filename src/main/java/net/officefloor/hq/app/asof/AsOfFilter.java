package net.officefloor.hq.app.asof;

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
import net.officefloor.hq.app.history.HistoryService;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * The as-of view. A request from a screen with an as-of date set carries it in {@value #HEADER}.
 * A read of a sheet is then answered from a scratch database holding the sheet as it stood at the
 * end of that date (see {@link HistoryService#tablesAsOf}), with the date as the sheet's today; any
 * change is refused (409) and writes nothing. Loading a sheet and signing in are not changes.
 */
@Component
public class AsOfFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-As-Of";
    private static final String SHEETS = "/api/sheets/";

    private final HistoryService history;
    private final AsOfTables tables;

    public AsOfFilter(HistoryService history, AsOfTables tables) {
        this.history = history;
        this.tables = tables;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader(HEADER);
        String path = request.getRequestURI().substring(request.getContextPath().length());
        if (header == null || header.isBlank() || !path.startsWith(SHEETS) || path.equals(SHEETS + "load")) {
            chain.doFilter(request, response);
            return;
        }
        LocalDate asOf;
        try {
            asOf = LocalDate.parse(header.strip());
        } catch (DateTimeParseException e) {
            refuse(response, HttpServletResponse.SC_BAD_REQUEST, "The as-of date must be a date.");
            return;
        }
        if (!"GET".equalsIgnoreCase(request.getMethod())) {
            refuse(response, HttpServletResponse.SC_CONFLICT,
                    "The sheet is shown as of " + asOf + ": nothing may be changed until the as-of date is cleared.");
            return;
        }
        String rest = path.substring(SHEETS.length());
        int slash = rest.indexOf('/');
        String sheetId = URLDecoder.decode(slash < 0 ? rest : rest.substring(0, slash), StandardCharsets.UTF_8);
        Optional<String> rows = history.tablesAsOf(sheetId, asOf);
        if (rows.isEmpty()) {
            chain.doFilter(request, response);   // no such sheet: answered as usual
            return;
        }
        try (Scratch scratch = tables.restore(rows.get(), sheetId, asOf)) {
            AsOfContext.set(scratch.dataSource());
            try {
                chain.doFilter(request, response);
            } finally {
                AsOfContext.clear();
            }
        }
    }

    private static void refuse(HttpServletResponse response, int status, String message) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        response.getWriter().write("{\"error\":\"" + message.replace("\"", "'") + "\"}");
    }
}
