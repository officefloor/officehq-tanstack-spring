package net.officefloor.hq.app.asof;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.sql.Date;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Optional;
import java.util.regex.Matcher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * The preview date a screen is set to. Like the as-of date it belongs to the signed-in user's screen, not to the sheet:
 * the screen sends it with every read it makes, in the {@value #HEADER} header (YYYY-MM-DD).
 * <p>
 * A read made with a preview date is answered from the sheet's current records as though the sheet's today were that
 * date: the whole request runs in one transaction in which the sheet's today is set to the preview date (and nothing
 * else: none of what a change of today brings — snapshots, scores, periods closed — is done), and the transaction is then
 * rolled back, so nothing is kept, nothing is audited and no other user sees it. Changes carry no preview date: they
 * use the sheet's real today. A screen set to an as-of date shows the sheet as it stood then, and ignores the preview.
 */
@Component
public class PreviewReads extends OncePerRequestFilter {

    public static final String HEADER = "X-Preview-Date";

    private final AsOfReads asOfReads;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;

    public PreviewReads(AsOfReads asOfReads, JdbcTemplate jdbc, PlatformTransactionManager transactionManager) {
        this.asOfReads = asOfReads;
        this.jdbc = jdbc;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    /** The preview date the request was made with, if any (a value that is not a date is no preview date). */
    static Optional<LocalDate> of(HttpServletRequest request) {
        String value = request.getHeader(HEADER);
        if (value == null || value.isBlank()) return Optional.empty();
        try {
            return Optional.of(LocalDate.parse(value.trim()));
        } catch (DateTimeParseException e) {
            return Optional.empty();
        }
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !"GET".equals(request.getMethod()) || of(request).isEmpty() || AsOf.of(request).isPresent()
                || !AsOf.sheetPath(request).matches();
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Optional<LocalDate> preview = of(request);
        Matcher m = AsOf.sheetPath(request);
        if (preview.isEmpty() || !m.matches()) {
            chain.doFilter(request, response);
            return;
        }
        String sheetId = m.group(1);
        try {
            // one swapped read of a sheet at a time: each one changes the same sheet row
            asOfReads.holding(sheetId, () -> {
                transactions.executeWithoutResult(status -> {
                    status.setRollbackOnly();
                    jdbc.update("update sheet set today = ? where id = ?", Date.valueOf(preview.get()), sheetId);
                    try {
                        chain.doFilter(request, response);
                    } catch (IOException | ServletException e) {
                        throw new Failed(e);
                    }
                });
                return null;
            });
        } catch (Failed f) {
            if (f.getCause() instanceof IOException io) throw io;
            throw (ServletException) f.getCause();
        }
    }

    private static final class Failed extends RuntimeException {
        Failed(Exception cause) {
            super(cause);
        }
    }
}
