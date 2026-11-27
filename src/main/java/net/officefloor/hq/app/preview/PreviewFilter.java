package net.officefloor.hq.app.preview;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.officefloor.hq.app.asof.AsOfFilter;
import net.officefloor.hq.app.sheet.SheetParentRepository;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.UriUtils;

/**
 * A user's screen previewed on a date. A read about a sheet carrying the {@value #HEADER} header (a
 * date) is answered over the sheet's current records as if its today were that date: the read runs,
 * exactly as it would now, in a transaction that sets the sheet's today to the date and is always rolled
 * back, so nothing is written, nothing a change of today does (snapshots, scores, auto-closing) happens,
 * and other users are unaffected. The consolidated figures over a sheet's tree are previewed with every
 * sheet of the tree on the date. A change carrying the header is left alone: it uses the sheet's real
 * today. The real today of a previewed sheet is kept in the request attribute {@value #REAL_TODAY}.
 * A screen shown as of a date (see {@link AsOfFilter}) is not previewed.
 */
@Component
public class PreviewFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-Preview";

    /** The request attribute holding the previewed sheet's real today. */
    public static final String REAL_TODAY = PreviewFilter.class.getName() + ".realToday";

    private static final Pattern SHEET_PATH = Pattern.compile("^/api/sheets/([^/]+)(/.*)?$");
    private static final Pattern TREE_PATH = Pattern.compile("^/api/consolidated/([^/]+)$");

    private final TransactionTemplate transactions;
    private final SheetParentRepository parents;
    private final JdbcTemplate jdbc;

    public PreviewFilter(PlatformTransactionManager transactionManager, SheetParentRepository parents,
            JdbcTemplate jdbc) {
        this.transactions = new TransactionTemplate(transactionManager);
        this.parents = parents;
        this.jdbc = jdbc;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String preview = request.getHeader(HEADER);
        String asOf = request.getHeader(AsOfFilter.HEADER);
        String method = request.getMethod();
        return preview == null || preview.isBlank() || (asOf != null && !asOf.isBlank())
                || !("GET".equals(method) || "HEAD".equals(method)) || sheetId(request) == null;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        LocalDate day;
        try {
            day = LocalDate.parse(request.getHeader(HEADER).strip());
        } catch (DateTimeParseException e) {
            response.setStatus(HttpStatus.BAD_REQUEST.value());
            response.setContentType("application/json");
            response.getWriter().write("{\"status\":400,\"error\":\"The preview date is not a date\"}");
            return;
        }
        String sheetId = sheetId(request);
        try {
            transactions.executeWithoutResult(status -> {
                status.setRollbackOnly();
                Set<String> shown = new LinkedHashSet<>();
                shown.add(sheetId);
                if (TREE_PATH.matcher(path(request)).matches()) {
                    shown.addAll(parents.descendants(sheetId));
                }
                for (String id : shown) {
                    // Taking the sheet's row first keeps two such views of one sheet from interleaving.
                    if (jdbc.update("UPDATE sheet SET today = today WHERE id = ?", id) == 0) {
                        continue;
                    }
                    if (id.equals(sheetId)) {
                        request.setAttribute(REAL_TODAY,
                                jdbc.queryForObject("SELECT today FROM sheet WHERE id = ?", LocalDate.class, id));
                    }
                    jdbc.update("UPDATE sheet SET today = ? WHERE id = ?", day, id);
                }
                try {
                    chain.doFilter(request, response);
                } catch (IOException | ServletException e) {
                    throw new Wrapped(e);
                }
            });
        } catch (Wrapped w) {
            if (w.getCause() instanceof IOException io) {
                throw io;
            }
            throw (ServletException) w.getCause();
        }
    }

    private static String path(HttpServletRequest request) {
        return request.getRequestURI().substring(request.getContextPath().length());
    }

    private static String sheetId(HttpServletRequest request) {
        String path = path(request);
        Matcher t = TREE_PATH.matcher(path);
        if (t.matches()) {
            return UriUtils.decode(t.group(1), StandardCharsets.UTF_8);
        }
        Matcher m = SHEET_PATH.matcher(path);
        if (!m.matches() || ("load".equals(m.group(1)) && m.group(2) == null)) {
            return null;
        }
        return UriUtils.decode(m.group(1), StandardCharsets.UTF_8);
    }

    private static final class Wrapped extends RuntimeException {
        Wrapped(Exception cause) {
            super(cause);
        }
    }
}
