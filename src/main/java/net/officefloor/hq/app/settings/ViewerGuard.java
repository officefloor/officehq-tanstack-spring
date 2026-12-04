package net.officefloor.hq.app.settings;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Map;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;

/**
 * Refuses (403) every change a viewer asks of a sheet: any request on a sheet that is not a GET;
 * and refuses (409) every change to an archived sheet, by anyone.
 * A handler marked {@link ViewerCounts} is let through, and does nothing for a viewer, or on an
 * archived sheet, itself.
 */
@Component
public class ViewerGuard implements HandlerInterceptor {

    private final SettingsService settings;
    private final SheetService sheets;

    public ViewerGuard(SettingsService settings, SheetService sheets) {
        this.settings = settings;
        this.sheets = sheets;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (HttpMethod.GET.matches(request.getMethod()) || HttpMethod.HEAD.matches(request.getMethod())
                || HttpMethod.OPTIONS.matches(request.getMethod())) {
            return true;
        }
        if (!(handler instanceof HandlerMethod method) || method.hasMethodAnnotation(ViewerCounts.class)) {
            return true;
        }
        @SuppressWarnings("unchecked")
        Map<String, String> vars = (Map<String, String>) request
                .getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
        if (vars == null) {
            return true;
        }
        String sheetId = vars.containsKey("sheetId") ? vars.get("sheetId") : vars.get("id");
        if (sheetId == null) {
            return true;
        }
        String user = request.getHeader("X-User");
        String name = user == null || user.isBlank() ? "?" : user.trim();
        if (settings.isViewer(sheetId, name)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "A viewer can change nothing");
        }
        if (sheets.isArchived(sheetId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "An archived sheet can change nothing");
        }
        return true;
    }
}
