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
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import net.officefloor.hq.app.sheet.SheetRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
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

    private final HistoryService history;
    private final SheetTables tables;
    private final SheetRepository sheets;
    private final TransactionTemplate tx;
    /** One as-of read of a sheet at a time: each puts the same rows in place. */
    private final ConcurrentHashMap<String, ReentrantLock> locks = new ConcurrentHashMap<>();

    public AsOfFilter(HistoryService history, SheetTables tables, SheetRepository sheets,
            PlatformTransactionManager transactions) {
        this.history = history;
        this.tables = tables;
        this.sheets = sheets;
        this.tx = new TransactionTemplate(transactions);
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
        Optional<LocalDate> today = sheets.findById(sheetId).map(s -> s.getToday());
        if (today.isEmpty()) {
            chain.doFilter(request, response);
            return;
        }
        // today not past the date: the sheet as it stands; else its rows as they stood then (none: empty)
        boolean live = !today.get().isAfter(asOf);
        String dumped = live ? null : history.tablesAsOf(sheetId, asOf).orElse(null);
        ReentrantLock lock = locks.computeIfAbsent(sheetId, k -> new ReentrantLock());
        lock.lock();
        AsOfContext.set(asOf);
        try {
            Exception failed = tx.execute(status -> {
                status.setRollbackOnly();
                if (live) {
                    tables.moveToday(sheetId, asOf);
                } else {
                    tables.restore(sheetId, dumped, asOf);
                }
                try {
                    chain.doFilter(request, response);
                    return null;
                } catch (IOException | ServletException e) {
                    return e;
                }
            });
            if (failed instanceof IOException io) {
                throw io;
            }
            if (failed instanceof ServletException se) {
                throw se;
            }
        } finally {
            AsOfContext.clear();
            lock.unlock();
        }
    }

    private static String path(HttpServletRequest request) {
        String uri = request.getRequestURI();
        String context = request.getContextPath();
        return context != null && uri.startsWith(context) ? uri.substring(context.length()) : uri;
    }
}
