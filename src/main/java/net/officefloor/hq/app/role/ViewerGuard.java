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

/** Refuses (409) every changing request a viewer makes on a sheet, before anything is written or
 *  audited, unless its handler is marked {@link ViewerPasses}. */
@Component
public class ViewerGuard implements HandlerInterceptor {

    private final RoleService roles;

    public ViewerGuard(RoleService roles) {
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
        String user = request.getHeader("X-User");
        if (sheetId == null || user == null || user.isBlank()) {
            return true;
        }
        if (roles.isViewer(sheetId, user.trim())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a viewer may change nothing");
        }
        return true;
    }
}
