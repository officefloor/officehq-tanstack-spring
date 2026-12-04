package net.officefloor.hq.app.access;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.officefloor.hq.app.session.CurrentUser;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * An archived sheet refuses (423) every change anyone asks of it, the same way: everything on it
 * stays visible, nothing is written and nothing audited.
 *
 * A viewer sees everything and changes nothing: every change a viewer asks of a sheet (a POST, PUT,
 * PATCH or DELETE under {@code /api/sheets/<id>/}) is refused (403) before it reaches its handler,
 * so nothing is written and nothing audited. Loading a sheet is not a change. A bulk button is let
 * through: it takes each selected item exactly as its own button would, so a viewer's bulk press
 * goes through with every selected item refused and nothing done. Generating plan claims or
 * periods is the same: a viewer's press goes through and makes nothing.
 */
@Configuration
public class ViewerGuard implements WebMvcConfigurer, HandlerInterceptor {

    private static final Pattern SHEET_PATH = Pattern.compile("^/api/sheets/([^/]+)(/.*)$");
    private static final Set<String> CHANGES = Set.of("POST", "PUT", "PATCH", "DELETE");
    /** The bulk buttons: each selected item is refused on its own, so the press goes through. */
    private static final Set<String> BULK = Set.of("/claims/bulk-open", "/claims/bulk-settle", "/claims/bulk-void",
            "/people/bulk-grade", "/people/bulk-retire", "/people/bulk-hold", "/plans/generate", "/periods/generate",
            "/periods/generate-fy", "/periods/generate-quarters");

    private final AccessService access;
    private final CurrentUser currentUser;
    private final SheetService sheets;

    public ViewerGuard(AccessService access, CurrentUser currentUser, SheetService sheets) {
        this.access = access;
        this.sheets = sheets;
        this.currentUser = currentUser;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this).addPathPatterns("/api/sheets/**");
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!CHANGES.contains(request.getMethod())) {
            return true;
        }
        String path = request.getRequestURI().substring(request.getContextPath().length());
        Matcher m = SHEET_PATH.matcher(path);
        if (!m.matches() || BULK.contains(m.group(2))) {
            return true;
        }
        HttpSession session = request.getSession(false);
        String user = session == null ? null : currentUser.find(session);
        if (user == null) {
            return true; // the handler refuses one not signed in
        }
        String sheetId = URLDecoder.decode(m.group(1), StandardCharsets.UTF_8);
        if (sheets.isArchived(sheetId)) {
            throw new ResponseStatusException(HttpStatus.LOCKED, "the sheet is archived: nothing may change");
        }
        if (access.isViewer(sheetId, user)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "a viewer may not change anything");
        }
        return true;
    }
}
