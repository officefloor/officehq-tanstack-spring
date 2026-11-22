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
import java.util.concurrent.locks.ReentrantLock;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * The as-of view, and the record it is drawn from.
 *
 * <p>A screen showing the sheet as of a date sends that date with every request, in the
 * {@value #HEADER} header. While it is set, every read of the sheet is answered from the sheet as it
 * stood at the end of that date (see {@link SnapshotService}), with the date standing in for the
 * sheet's today; every change is refused (409) before anything is read or written. Loading the
 * sheet is not a change, and goes through.
 *
 * <p>Without the header, every change on a sheet that goes through is followed by keeping the sheet
 * as it then stands, against the sheet's today. The first load of a sheet keeps it as it starts,
 * against the earliest date, so a date before every change shows the empty sheet.
 */
@Component
@org.springframework.core.annotation.Order(org.springframework.core.Ordered.LOWEST_PRECEDENCE - 1)
public class AsOfFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-As-Of";
    private static final String PREFIX = "/api/sheets/";

    private final SnapshotService snapshots;
    private final TransactionTemplate tx;

    public AsOfFilter(SnapshotService snapshots, PlatformTransactionManager transactions) {
        this.snapshots = snapshots;
        this.tx = new TransactionTemplate(transactions);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        if (!path.startsWith(PREFIX)) {
            chain.doFilter(request, response);
            return;
        }
        String rest = path.substring(PREFIX.length());
        int slash = rest.indexOf('/');
        String sheet = URLDecoder.decode(slash < 0 ? rest : rest.substring(0, slash), StandardCharsets.UTF_8).strip();
        String tail = slash < 0 ? "" : rest.substring(slash);
        boolean read = "GET".equalsIgnoreCase(request.getMethod()) || "HEAD".equalsIgnoreCase(request.getMethod());
        boolean load = tail.equals("/load");

        String header = request.getHeader(HEADER);
        LocalDate asOf = null;
        if (header != null && !header.isBlank()) {
            try {
                asOf = LocalDate.parse(header.strip());
            } catch (DateTimeParseException e) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST, "The as-of date is not a date.");
                return;
            }
        }

        if (asOf != null && !read && !load) {
            response.sendError(HttpServletResponse.SC_CONFLICT, "No change can be made while the sheet is shown as of a date.");
            return;
        }
        // the consolidated figures span the sheet's whole tree: every sheet of it is laid out as it
        // stood at the end of the date, with the date as its today
        if (asOf != null && read && !sheet.isEmpty()) {
            view(sheet, asOf, tail.equals("/consolidated"), request, response, chain);
            return;
        }

        chain.doFilter(request, response);

        if (!read && !sheet.isEmpty() && response.getStatus() >= 200 && response.getStatus() < 300) {
            keep(sheet, load);
        }
    }

    /** Answers a read from the sheet as it stood at the end of the date. */
    private void view(String sheet, LocalDate asOf, boolean tree, HttpServletRequest request, HttpServletResponse response,
            FilterChain chain) throws IOException, ServletException {
        if (snapshots.today(sheet) == null) {
            chain.doFilter(request, response); // a sheet never loaded: nothing to show as of any date
            return;
        }
        ReentrantLock viewing = snapshots.viewing();
        viewing.lock();
        try {
            Exception failed = tx.execute(status -> {
                status.setRollbackOnly();
                try {
                    if (tree) {
                        snapshots.enterTree(sheet, asOf);
                    } else {
                        snapshots.enter(sheet, asOf);
                    }
                    chain.doFilter(request, response);
                    return null;
                } catch (IOException | ServletException e) {
                    return e;
                } finally {
                    snapshots.leave();
                }
            });
            if (failed instanceof IOException io) {
                throw io;
            }
            if (failed instanceof ServletException se) {
                throw se;
            }
        } finally {
            viewing.unlock();
        }
    }

    /** Keeps the sheet as it stands after a change (or, on its first load, as it starts). */
    private void keep(String sheet, boolean load) {
        LocalDate today = snapshots.today(sheet);
        if (today == null) {
            return;
        }
        if (load) {
            if (!snapshots.any(sheet)) {
                snapshots.take(sheet, LocalDate.of(1, 1, 1));
            }
            return;
        }
        snapshots.take(sheet, today);
    }
}
