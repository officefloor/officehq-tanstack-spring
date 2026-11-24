package net.officefloor.hq.app;

import net.officefloor.hq.app.role.ArchiveGuard;
import net.officefloor.hq.app.role.ViewerGuard;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** Registers the API's request interceptors. */
@Configuration
public class WebConfig implements WebMvcConfigurer {

    private final ViewerGuard viewerGuard;
    private final ArchiveGuard archiveGuard;

    public WebConfig(ViewerGuard viewerGuard, ArchiveGuard archiveGuard) {
        this.viewerGuard = viewerGuard;
        this.archiveGuard = archiveGuard;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(viewerGuard).addPathPatterns("/api/sheets/**");
        registry.addInterceptor(archiveGuard).addPathPatterns("/api/sheets/**");
    }
}
