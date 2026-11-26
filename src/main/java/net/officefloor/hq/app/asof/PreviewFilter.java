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
import net.officefloor.hq.app.sheet.SheetRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * The preview date. A request from a screen with a preview date set carries it in {@value #HEADER}.
 * A read of a sheet is then answered from a scratch database holding the sheet's rows as they stand
 * now, with the preview date as the sheet's today: every figure reads as if today were that date,
 * over the current records. Nothing a change of today does (snapshots, scores, auto-closing) runs on
 * the store, and nothing is audited. A change is not affected: it goes to the store and uses the
 * sheet's real today. An as-of date, when one is set too, takes precedence.
 */
@Component
public class PreviewFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-Preview";
    private static final String SHEETS = "/api/sheets/";

    private final AsOfTables tables;
    private final SheetRepository sheets;
    private final TransactionTemplate readOnly;

    public PreviewFilter(AsOfTables tables, SheetRepository sheets, PlatformTransactionManager transactions) {
        this.tables = tables;
        this.sheets = sheets;
        this.readOnly = new TransactionTemplate(transactions);
        this.readOnly.setReadOnly(true);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader(HEADER);
        String asOf = request.getHeader(AsOfFilter.HEADER);
        String path = request.getRequestURI().substring(request.getContextPath().length());
        if (header == null || header.isBlank() || (asOf != null && !asOf.isBlank()) || AsOfContext.active()
                || !"GET".equalsIgnoreCase(request.getMethod())
                || !path.startsWith(SHEETS) || path.equals(SHEETS + "load")) {
            chain.doFilter(request, response);
            return;
        }
        LocalDate preview;
        try {
            preview = LocalDate.parse(header.strip());
        } catch (DateTimeParseException e) {
            chain.doFilter(request, response);   // no usable preview: read as it stands
            return;
        }
        String rest = path.substring(SHEETS.length());
        int slash = rest.indexOf('/');
        String sheetId = URLDecoder.decode(slash < 0 ? rest : rest.substring(0, slash), StandardCharsets.UTF_8);
        String rows = readOnly.execute(s -> sheets.existsById(sheetId) ? tables.dump(sheetId) : null);
        if (rows == null) {
            chain.doFilter(request, response);   // no such sheet: answered as usual
            return;
        }
        try (Scratch scratch = tables.restore(rows, sheetId, preview)) {
            AsOfContext.set(scratch.dataSource());
            try {
                chain.doFilter(request, response);
            } finally {
                AsOfContext.clear();
            }
        }
    }
}
