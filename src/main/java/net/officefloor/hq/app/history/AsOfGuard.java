package net.officefloor.hq.app.history;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.server.ResponseStatusException;

/**
 * Refuses every change made from a screen showing the sheet as of a date ({@link AsOf}): any
 * request other than a read is refused (409) before it reaches its handler, so nothing is written
 * to the store or the audit file. Loading a sheet is not a change and still goes through, nor is
 * choosing one's own locale (how figures are shown, not what the sheet holds).
 */
@Configuration
public class AsOfGuard implements WebMvcConfigurer, HandlerInterceptor {

    /** Loading (or starting) a sheet: allowed while an as-of date is set. */
    private static final String LOAD = "/api/sheets/load";

    /** Choosing one's own locale on a sheet: allowed while an as-of date is set. */
    private static final String LOCALE = "^/api/sheets/[^/]+/locale$";

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this).addPathPatterns("/api/**");
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        String method = request.getMethod();
        boolean read = "GET".equals(method) || "HEAD".equals(method) || "OPTIONS".equals(method);
        if (!read && !LOAD.equals(request.getRequestURI())
                && !request.getRequestURI().matches(LOCALE) && AsOf.of(request).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Nothing can be changed while the sheet is shown as of a date");
        }
        return true;
    }
}
