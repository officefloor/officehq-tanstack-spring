package net.officefloor.hq.app.asof;

import jakarta.persistence.EntityManager;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.ContentCachingResponseWrapper;

/**
 * The as-of view, for every request on a sheet ({@code /api/sheets/<id>} and below).
 *
 * A screen showing the sheet as of a date sends it in the {@value #HEADER} header (yyyy-MM-dd).
 * A read with it is answered from the sheet as of that date ({@link AsOfService#putBack}) inside a
 * transaction that is rolled back, so nothing it does is kept or audited; every change asked with
 * it is refused (409) before it reaches its handler.
 *
 * Every change taken without it has the sheet's state recorded right after it, before its answer
 * is sent: changes to one sheet are taken one at a time here, so each recorded state is exactly
 * the sheet after that change, with the today it was made on.
 *
 * A read may also carry a preview date ({@value #PREVIEW_HEADER}): it is answered with that date
 * standing in for the sheet's today, and nothing a change of today does happens.
 */
@Component
public class AsOfFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-As-Of";

    /**
     * A screen previewing a date sends it in this header (yyyy-MM-dd) on its reads: the read is
     * answered over the sheet's current records (or as of its as-of date) with the date standing in
     * for the sheet's today, inside a transaction that is rolled back, so nothing it does is kept or
     * audited. A change ignores it: every change uses the sheet's real today.
     */
    public static final String PREVIEW_HEADER = "X-Preview";

    private static final Pattern SHEET_PATH = Pattern.compile("^/api/sheets/([^/]+)(/.*)?$");
    private static final Set<String> CHANGES = Set.of("POST", "PUT", "PATCH", "DELETE");

    private final AsOfService asOf;
    private final TransactionTemplate transactions;
    private final EntityManager entityManager;
    private final ConcurrentHashMap<String, ReentrantLock> locks = new ConcurrentHashMap<>();

    public AsOfFilter(AsOfService asOf, PlatformTransactionManager transactionManager, EntityManager entityManager) {
        this.asOf = asOf;
        this.transactions = new TransactionTemplate(transactionManager);
        this.entityManager = entityManager;
    }

    /**
     * The date the current request shows its sheet as of; null when it shows it as it is now (or
     * there is no current request). Only the sheet itself is put back: anything read from another
     * sheet (a parent's rates) has to be taken as it stood then by whoever reads it.
     */
    public static LocalDate currentDay() {
        if (!(org.springframework.web.context.request.RequestContextHolder.getRequestAttributes()
                instanceof org.springframework.web.context.request.ServletRequestAttributes attrs)) {
            return null;
        }
        String header = attrs.getRequest().getHeader(HEADER);
        if (header == null || header.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(header.trim());
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        Matcher m = SHEET_PATH.matcher(path);
        boolean change = CHANGES.contains(request.getMethod());
        if (!m.matches() || (change && m.group(2) == null)) {
            // not on a sheet (loading one by id is not a change to it)
            chain.doFilter(request, response);
            return;
        }
        String sheetId = URLDecoder.decode(m.group(1), StandardCharsets.UTF_8);
        String header = request.getHeader(HEADER);
        boolean viewingAsOf = header != null && !header.isBlank();
        if (change) {
            if (viewingAsOf) {
                response.sendError(HttpStatus.CONFLICT.value(), "nothing may change while the sheet is shown as of a date");
                return;
            }
            takeChange(sheetId, request, response, chain);
            return;
        }
        String previewHeader = request.getHeader(PREVIEW_HEADER);
        boolean previewing = previewHeader != null && !previewHeader.isBlank();
        if (!viewingAsOf && !previewing) {
            chain.doFilter(request, response);
            return;
        }
        LocalDate day = null;
        LocalDate preview = null;
        try {
            if (viewingAsOf) {
                day = LocalDate.parse(header.trim());
            }
            if (previewing) {
                preview = LocalDate.parse(previewHeader.trim());
            }
        } catch (DateTimeParseException e) {
            response.sendError(HttpStatus.BAD_REQUEST.value(), "not a date: " + (viewingAsOf ? header : previewHeader));
            return;
        }
        readAsOf(sheetId, day, preview, request, response, chain);
    }

    private void takeChange(String sheetId, HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        ContentCachingResponseWrapper held = new ContentCachingResponseWrapper(response);
        ReentrantLock lock = locks.computeIfAbsent(sheetId, k -> new ReentrantLock());
        lock.lock();
        try {
            chain.doFilter(request, held);
            int status = held.getStatus();
            if (status >= 200 && status < 300) {
                asOf.record(sheetId);
            }
        } finally {
            lock.unlock();
            held.copyBodyToResponse();
        }
    }

    /**
     * Answers a read on a transaction that is rolled back: the sheet as of {@code day} (none: as it
     * is now), with {@code preview} (if any) standing in for its today.
     */
    private void readAsOf(String sheetId, LocalDate day, LocalDate preview, HttpServletRequest request,
            HttpServletResponse response, FilterChain chain) throws ServletException, IOException {
        ContentCachingResponseWrapper held = new ContentCachingResponseWrapper(response);
        try {
            transactions.executeWithoutResult(tx -> {
                tx.setRollbackOnly();
                if (day != null) {
                    asOf.putBack(sheetId, day);
                }
                if (preview != null) {
                    asOf.preview(sheetId, preview);
                }
                entityManager.clear();
                try {
                    chain.doFilter(request, held);
                } catch (IOException | ServletException e) {
                    throw new IllegalStateException(e);
                }
            });
        } catch (IllegalStateException e) {
            if (e.getCause() instanceof IOException io) {
                throw io;
            }
            if (e.getCause() instanceof ServletException se) {
                throw se;
            }
            throw e;
        }
        held.copyBodyToResponse();
    }
}
