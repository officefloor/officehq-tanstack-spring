package net.officefloor.hq.app.history;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.concurrent.locks.ReentrantLock;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * The preview date. A read on a sheet that carries a preview date (the X-Preview header,
 * yyyy-MM-dd) comes from a screen showing the sheet's current records as if its today were that
 * date: the read is answered inside a transaction of its own where only the sheet's today is moved
 * to the date, which is then rolled back, so nothing is stored and nothing audited, and nothing a
 * change of today does (snapshots, scores, auto-closing) happens.
 * <p>
 * Every change passes through untouched: it uses the sheet's real today. Under an as-of date
 * (see {@link AsOfFilter}) the as-of view stands and the preview is not applied.
 * The preview belongs to the signed-in user's screen only: other requests are untouched.
 */
@Component
public class PreviewFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-Preview";

    private static final Pattern SHEET_PATH = Pattern.compile("^/api/sheets/([A-Za-z0-9._-]+)(/.*)?$");

    private final SheetHistory history;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate rolledBack;

    public PreviewFilter(SheetHistory history, JdbcTemplate jdbc, PlatformTransactionManager transactions) {
        this.history = history;
        this.jdbc = jdbc;
        this.rolledBack = new TransactionTemplate(transactions);
        this.rolledBack.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String header = request.getHeader(HEADER);
        String asOf = request.getHeader(AsOfFilter.HEADER);
        String method = request.getMethod();
        return header == null || header.isBlank() || (asOf != null && !asOf.isBlank())
                || !("GET".equals(method) || "HEAD".equals(method))
                || !SHEET_PATH.matcher(path(request)).matches();
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        LocalDate preview;
        try {
            preview = LocalDate.parse(request.getHeader(HEADER).trim());
        } catch (DateTimeParseException e) {
            response.sendError(HttpStatus.BAD_REQUEST.value(), "The preview date is a date, yyyy-mm-dd.");
            return;
        }
        Matcher m = SHEET_PATH.matcher(path(request));
        m.matches();
        String sheetId = m.group(1);
        ReentrantLock lock = history.lockFor(sheetId);
        lock.lock();
        try {
            rolledBack.executeWithoutResult(status -> {
                status.setRollbackOnly();
                jdbc.update("UPDATE sheet SET today = ? WHERE id = ?", preview, sheetId);
                try {
                    chain.doFilter(request, response);
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                } catch (ServletException e) {
                    throw new IllegalStateException(e);
                }
            });
        } finally {
            lock.unlock();
        }
    }

    private static String path(HttpServletRequest request) {
        String uri = request.getRequestURI();
        String context = request.getContextPath();
        return context != null && !context.isEmpty() && uri.startsWith(context) ? uri.substring(context.length()) : uri;
    }
}
