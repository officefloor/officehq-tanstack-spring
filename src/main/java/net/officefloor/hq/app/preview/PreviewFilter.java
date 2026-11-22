package net.officefloor.hq.app.preview;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.Set;
import javax.sql.DataSource;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * The preview date of a screen.
 *
 * <p>A screen previewing the sheet on a date sends that date with every read, in the
 * {@value #HEADER} header. Such a read is answered within a transaction that sets the sheet's today
 * (and that of every sheet below it) to the date, over the sheet's records as they stand, and is
 * then rolled back: every figure is worked out as if the date were today, while nothing is written
 * and nothing that a change of today does (snapshots, scores, auto-closing) happens. Changes never
 * carry the header (and it is ignored on them), so every change uses the sheet's real today.
 *
 * <p>Runs inside the as-of view when both are set: the view's records, with the preview as today.
 */
@Component
@Order(Ordered.LOWEST_PRECEDENCE)
public class PreviewFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-Preview";
    private static final String PREFIX = "/api/sheets/";

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;

    public PreviewFilter(DataSource dataSource, PlatformTransactionManager transactions) {
        this.jdbc = new JdbcTemplate(dataSource);
        this.tx = new TransactionTemplate(transactions);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        String header = request.getHeader(HEADER);
        boolean read = "GET".equalsIgnoreCase(request.getMethod()) || "HEAD".equalsIgnoreCase(request.getMethod());
        if (!path.startsWith(PREFIX) || !read || header == null || header.isBlank()) {
            chain.doFilter(request, response);
            return;
        }
        LocalDate preview;
        try {
            preview = LocalDate.parse(header.strip());
        } catch (DateTimeParseException e) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "The preview date is not a date.");
            return;
        }
        String rest = path.substring(PREFIX.length());
        int slash = rest.indexOf('/');
        String sheet = URLDecoder.decode(slash < 0 ? rest : rest.substring(0, slash), StandardCharsets.UTF_8).strip();
        if (sheet.isEmpty()) {
            chain.doFilter(request, response);
            return;
        }

        Exception failed = tx.execute(status -> {
            status.setRollbackOnly();
            try {
                // unqualified, so an as-of view (which points the session at its own schema) is previewed too
                for (String s : tree(sheet)) {
                    jdbc.update("UPDATE SHEET SET today = ? WHERE id = ?", preview, s);
                }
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
    }

    /** The sheet and every sheet below it. */
    private Set<String> tree(String sheet) {
        Set<String> seen = new HashSet<>();
        Deque<String> todo = new ArrayDeque<>();
        todo.add(sheet);
        while (!todo.isEmpty()) {
            String s = todo.poll();
            if (seen.add(s)) {
                todo.addAll(jdbc.queryForList("SELECT id FROM SHEET WHERE parent_id = ?", String.class, s));
            }
        }
        return seen;
    }
}
