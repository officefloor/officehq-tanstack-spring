package net.officefloor.hq.app.history;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * The as-of view. A request on a sheet that carries an as-of date (the X-As-Of header, yyyy-MM-dd)
 * comes from a screen showing the sheet as it stood at the end of that date:
 * <ul>
 * <li>a read is answered inside a transaction of its own where {@link SheetHistory} has put the
 * sheet back as of the date (the date standing in for the sheet's today), which is then rolled
 * back, so nothing is stored and nothing audited;</li>
 * <li>every change is refused (409) and does nothing.</li>
 * </ul>
 * The as-of date belongs to the signed-in user's screen only: other requests are untouched.
 */
@Component
public class AsOfFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-As-Of";

    private static final Pattern SHEET_PATH = Pattern.compile("^/api/sheets/([A-Za-z0-9._-]+)(/.*)?$");

    private final SheetHistory history;
    private final TransactionTemplate rolledBack;
    /** As-of reads of one sheet run one at a time: each rewrites the same rows before rolling back. */
    private final ConcurrentHashMap<String, ReentrantLock> locks = new ConcurrentHashMap<>();

    public AsOfFilter(SheetHistory history, PlatformTransactionManager transactions) {
        this.history = history;
        this.rolledBack = new TransactionTemplate(transactions);
        this.rolledBack.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String header = request.getHeader(HEADER);
        return header == null || header.isBlank() || !SHEET_PATH.matcher(path(request)).matches();
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        LocalDate asOf;
        try {
            asOf = LocalDate.parse(request.getHeader(HEADER).trim());
        } catch (DateTimeParseException e) {
            response.sendError(HttpStatus.BAD_REQUEST.value(), "The as-of date is a date, yyyy-mm-dd.");
            return;
        }
        String method = request.getMethod();
        if (!"GET".equals(method) && !"HEAD".equals(method)) {
            response.sendError(HttpStatus.CONFLICT.value(), "Nothing can change while the sheet is shown as of a date.");
            return;
        }
        Matcher m = SHEET_PATH.matcher(path(request));
        m.matches();
        String sheetId = m.group(1);
        ReentrantLock lock = locks.computeIfAbsent(sheetId, k -> new ReentrantLock());
        lock.lock();
        try {
            rolledBack.executeWithoutResult(status -> {
                status.setRollbackOnly();
                history.restore(sheetId, asOf);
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
