package net.officefloor.hq.app.sheet;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * An archived sheet is shown in full and changes nothing: every request that would change it is refused (409,
 * nothing written) before it reaches its controller. Loading it is reading it; a bulk action goes through to its
 * service, which reports nothing done and every selected item refused.
 */
@Configuration
public class ArchiveGuard implements WebMvcConfigurer, HandlerInterceptor {

    private static final Pattern SHEET_PATH = Pattern.compile("^/api/sheets/([^/]+)(/.*)?$");

    /** Requests still made on an archived sheet: loading it, cloning it (which changes only the clone), and the bulk
     *  actions (which do nothing on it). */
    private static final Set<String> PASSED = Set.of("/load", "/clone", "/claims/bulk-open", "/claims/bulk-settle", "/claims/bulk-reassign", "/claims/bulk-void");

    private final SheetArchiveService archives;

    public ArchiveGuard(SheetArchiveService archives) {
        this.archives = archives;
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
        if (!archives.isArchived(m.group(1))) return true;
        response.sendError(HttpStatus.CONFLICT.value(), "the sheet is archived");
        return false;
    }
}
