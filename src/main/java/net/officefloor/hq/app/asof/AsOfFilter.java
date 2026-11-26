package net.officefloor.hq.app.asof;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.officefloor.hq.app.history.SheetHistoryService;
import net.officefloor.hq.app.sheet.SheetParentRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.UriUtils;

/**
 * A user's screen shown as of a date. A request about a sheet carrying the {@value #HEADER} header
 * (a date) is answered from the sheet as it stood at the end of the last day on or before that date,
 * its today that date (see {@link SheetHistoryService#showAsOf}): the request runs, exactly as it
 * would for the sheet now, in a transaction that puts that state in the store and is always rolled
 * back, so nothing is ever written and other users are unaffected. Every change asked for with the
 * header (anything but a read) is refused. The sheet's ancestors (whose rates it falls back on) are
 * shown as of the date the same way.
 */
@Component
public class AsOfFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-As-Of";

    /** A request about one sheet: {@code /api/sheets/<id>} and below (not {@code /api/sheets/load}). */
    private static final Pattern SHEET_PATH = Pattern.compile("^/api/sheets/([^/]+)(/.*)?$");

    private final SheetHistoryService history;
    private final TransactionTemplate transactions;
    private final SheetParentRepository parents;

    public AsOfFilter(SheetHistoryService history, PlatformTransactionManager transactionManager,
            SheetParentRepository parents) {
        this.parents = parents;
        this.history = history;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String asOf = request.getHeader(HEADER);
        return asOf == null || asOf.isBlank() || sheetId(request) == null;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        LocalDate day;
        try {
            day = LocalDate.parse(request.getHeader(HEADER).strip());
        } catch (DateTimeParseException e) {
            refuse(response, HttpStatus.BAD_REQUEST, "The as-of date is not a date");
            return;
        }
        String method = request.getMethod();
        if (!"GET".equals(method) && !"HEAD".equals(method)) {
            refuse(response, HttpStatus.CONFLICT, "Nothing can be changed while the sheet is shown as of a date");
            return;
        }
        String sheetId = sheetId(request);
        try {
            transactions.executeWithoutResult(status -> {
                status.setRollbackOnly();
                history.showAsOf(sheetId, day);
                // The rates the sheet falls back on are its ancestors' as they stood on the date too.
                for (String ancestor : parents.ancestors(sheetId, SheetParentRepository.RATE_LEVELS)) {
                    history.showAsOf(ancestor, day);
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

    private static String sheetId(HttpServletRequest request) {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        Matcher m = SHEET_PATH.matcher(path);
        if (!m.matches() || ("load".equals(m.group(1)) && m.group(2) == null)) {
            return null;
        }
        return UriUtils.decode(m.group(1), StandardCharsets.UTF_8);
    }

    private static void refuse(HttpServletResponse response, HttpStatus status, String message) throws IOException {
        response.setStatus(status.value());
        response.setContentType("application/json");
        response.getWriter().write("{\"status\":" + status.value() + ",\"error\":\"" + message + "\"}");
    }

    private static final class Wrapped extends RuntimeException {
        Wrapped(Exception cause) {
            super(cause);
        }
    }
}
