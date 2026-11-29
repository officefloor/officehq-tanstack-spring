package net.officefloor.hq.app.settings;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.officefloor.hq.app.session.CurrentUser;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * A viewer sees every screen and changes nothing: every request that would change a sheet is refused (403, nothing
 * written) before it reaches its controller. Loading a sheet is reading it; a bulk action goes through to its service,
 * which reports nothing done and every selected item refused.
 */
@Configuration
public class ViewerGuard implements WebMvcConfigurer, HandlerInterceptor {

    private static final Pattern SHEET_PATH = Pattern.compile("^/api/sheets/([^/]+)(/.*)?$");

    /** Requests a viewer may still make: reading (loading) a sheet, and the bulk actions generating plan claims and generating periods (which do nothing for one). */
    private static final Set<String> PASSED = Set.of("/load", "/claims/bulk-open", "/claims/bulk-settle", "/claims/bulk-reassign", "/claims/bulk-void", "/people/bulk-grade", "/people/bulk-retire", "/people/bulk-hold", "/plans/generate", "/periods/generate");

    private final SettingService settings;

    public ViewerGuard(SettingService settings) {
        this.settings = settings;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this).addPathPatterns("/api/sheets/**");
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        String method = request.getMethod();
        if ("GET".equals(method) || "HEAD".equals(method) || "OPTIONS".equals(method)) return true;
        Matcher m = SHEET_PATH.matcher(request.getRequestURI().substring(request.getContextPath().length()));
        if (!m.matches()) return true;
        String rest = m.group(2) == null ? "" : m.group(2);
        if (PASSED.contains(rest)) return true;
        var session = request.getSession(false);
        String user = session == null ? null : CurrentUser.of(session);
        if (user == null) return true; // the controller refuses it: sign in first
        if (settings.roleOf(m.group(1), user).mayChange()) return true;
        response.sendError(HttpStatus.FORBIDDEN.value(), "a viewer may change nothing");
        return false;
    }
}
