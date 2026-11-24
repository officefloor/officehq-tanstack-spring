package net.officefloor.hq.app.role;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Map;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;

/** Refuses (409) every changing request on an archived sheet, by anyone, before anything is
 *  written or audited, unless its handler is marked {@link ViewerPasses} (loading the sheet, or a
 *  bulk action, whose service reports every selected item refused). */
@Component
public class ArchiveGuard implements HandlerInterceptor {

    private final RoleService roles;

    public ArchiveGuard(RoleService roles) {
        this.roles = roles;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!(handler instanceof HandlerMethod method) || HttpMethod.GET.matches(request.getMethod())
                || method.hasMethodAnnotation(ViewerPasses.class)) {
            return true;
        }
        @SuppressWarnings("unchecked")
        Map<String, String> vars = (Map<String, String>) request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
        String sheetId = vars == null ? null : vars.getOrDefault("sheetId", vars.get("id"));
        if (sheetId != null && roles.isArchived(sheetId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the sheet is archived");
        }
        return true;
    }
}
