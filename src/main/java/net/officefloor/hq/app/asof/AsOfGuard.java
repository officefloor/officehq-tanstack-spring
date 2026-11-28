package net.officefloor.hq.app.asof;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.regex.Matcher;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * A screen set to an as-of date shows the sheet as it stood then and changes nothing: every request it makes that would
 * change the sheet — a statement as of a date and the bulk actions included — is refused (409, nothing written, nothing
 * audited) before it reaches its controller. Loading a sheet is reading it.
 */
@Configuration
public class AsOfGuard implements WebMvcConfigurer, HandlerInterceptor {

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this).addPathPatterns("/api/sheets/**");
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        String method = request.getMethod();
        if ("GET".equals(method) || "HEAD".equals(method) || "OPTIONS".equals(method)) return true;
        if (AsOf.of(request).isEmpty()) return true;
        Matcher m = AsOf.sheetPath(request);
        if (!m.matches()) return true;
        if ("/load".equals(m.group(2))) return true;
        response.sendError(HttpStatus.CONFLICT.value(), "the screen shows the sheet as of a past date");
        return false;
    }
}
