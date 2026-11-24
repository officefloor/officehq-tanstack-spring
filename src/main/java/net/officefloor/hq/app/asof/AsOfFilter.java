package net.officefloor.hq.app.asof;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * The as-of view. A request for a sheet carrying the {@code X-As-Of} header (YYYY-MM-DD) is made by a
 * screen showing the sheet as it stood at the end of that date:
 * <ul>
 * <li>a read (or loading the sheet) is answered by the ordinary handler, inside a transaction that
 * first rebuilds the sheet as of the date (see {@link SheetHistory#rebuild}) and is always rolled
 * back, so it writes nothing to the store and nothing to the audit file;</li>
 * <li>every change is refused (409) before anything is written.</li>
 * </ul>
 * Every change that goes through (without the header) keeps a snapshot of the sheet afterwards,
 * stamped with the sheet's today; loading a sheet keeps one, undated, the first time.
 */
@Component
public class AsOfFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-As-Of";

    private static final Pattern SHEET_PATH = Pattern.compile("^/api/sheets/([^/]+)(/.*)?$");

    private final SheetHistory history;
    private final SheetService sheets;
    private final TransactionTemplate rolledBack;
    /** As-of reads of one sheet run one at a time: each rebuilds the same rows. */
    private final ConcurrentHashMap<String, ReentrantLock> locks = new ConcurrentHashMap<>();

    private final net.officefloor.hq.app.rate.RateChain rateChain;

    public AsOfFilter(SheetHistory history, SheetService sheets, PlatformTransactionManager transactions,
            net.officefloor.hq.app.rate.RateChain rateChain) {
        this.rateChain = rateChain;
        this.history = history;
        this.sheets = sheets;
        this.rolledBack = new TransactionTemplate(transactions);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !SHEET_PATH.matcher(request.getRequestURI()).matches();
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Matcher m = SHEET_PATH.matcher(request.getRequestURI());
        if (!m.matches()) {
            chain.doFilter(request, response);
            return;
        }
        String sheetId = m.group(1);
        String rest = m.group(2) == null ? "" : m.group(2);
        boolean read = HttpMethod.GET.matches(request.getMethod());
        boolean load = HttpMethod.POST.matches(request.getMethod()) && rest.equals("/load");
        String user = request.getHeader("X-User");
        String header = request.getHeader(HEADER);

        if (header == null || header.isBlank()) {
            chain.doFilter(request, response);
            if (response.getStatus() < 400 && !read) {
                if (load) {
                    history.keep(sheetId, true);
                } else {
                    history.keep(sheetId, false);
                }
            }
            return;
        }

        LocalDate asOf;
        try {
            asOf = LocalDate.parse(header.trim());
        } catch (DateTimeParseException e) {
            refuse(response, HttpStatus.BAD_REQUEST, "the as-of date is not a date");
            return;
        }
        if (!read && !load) {
            refuse(response, HttpStatus.CONFLICT, "the sheet is shown as of a date: nothing may be changed");
            return;
        }
        if (load && user != null && !user.isBlank() && sheetId.matches("[A-Za-z0-9_.-]+") && sheetId.length() <= 100) {
            // Loading an id never used starts an empty sheet, as it would without the as-of date.
            sheets.load(sheetId, user.trim());
            history.keep(sheetId, true);
        }
        ReentrantLock lock = locks.computeIfAbsent(sheetId, k -> new ReentrantLock());
        lock.lock();
        try {
            rolledBack.executeWithoutResult(status -> {
                status.setRollbackOnly();
                history.rebuild(sheetId, asOf);
                // The rates the sheet takes from its parents are theirs as of the same date, by the parent's
                // own today: as first loaded when no change was made by then. A parent with no history kept
                // gives them as they stand.
                for (String ancestor : rateChain.ancestors(sheetId, net.officefloor.hq.app.rate.RateChain.LEVELS_UP)) {
                    if (history.isKept(ancestor)) {
                        history.rebuild(ancestor, asOf);
                    }
                }
                try {
                    chain.doFilter(request, response);
                } catch (IOException | ServletException e) {
                    throw new IllegalStateException(e);
                }
            });
        } finally {
            lock.unlock();
        }
    }

    private static void refuse(HttpServletResponse response, HttpStatus status, String why) throws IOException {
        response.setStatus(status.value());
        response.setContentType("application/json");
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write("{\"error\":\"" + why + "\"}");
    }
}
