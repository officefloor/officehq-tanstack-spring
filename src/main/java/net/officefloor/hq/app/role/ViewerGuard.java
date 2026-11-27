package net.officefloor.hq.app.role;

import jakarta.servlet.http.HttpServletRequest;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.util.Map;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.HttpStatus;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.mvc.method.annotation.RequestBodyAdviceAdapter;
import org.springframework.web.server.ResponseStatusException;

/**
 * A viewer can change nothing. Every change to a sheet is a request whose body names who takes it
 * ({@code by}); when that user is a viewer of the sheet the request is refused before it reaches its
 * handler, so it writes nothing. A handler marked {@link ViewerGoesThrough} (a bulk or generate
 * action) is let through and does nothing for a viewer itself. Likewise every change to an archived
 * sheet is refused here, a bulk action again doing nothing itself.
 */
@ControllerAdvice
public class ViewerGuard extends RequestBodyAdviceAdapter {

    private final RoleService roles;
    private final SheetService sheets;

    public ViewerGuard(RoleService roles, SheetService sheets) {
        this.roles = roles;
        this.sheets = sheets;
    }

    @Override
    public boolean supports(MethodParameter parameter, Type targetType,
            Class<? extends HttpMessageConverter<?>> converterType) {
        return true;
    }

    @Override
    public Object afterBodyRead(Object body, HttpInputMessage inputMessage, MethodParameter parameter,
            Type targetType, Class<? extends HttpMessageConverter<?>> converterType) {
        if (parameter.hasMethodAnnotation(ViewerGoesThrough.class)) {
            return body;
        }
        String by = by(body);
        String sheet = sheetId();
        if (by != null && sheet != null && sheets.isArchived(sheet)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the sheet is archived");
        }
        if (by != null && sheet != null && roles.isViewer(sheet, by.trim())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "a viewer can change nothing");
        }
        return body;
    }

    /** Who takes the change: the body's {@code by}, if it has one. */
    private static String by(Object body) {
        if (body == null || !body.getClass().isRecord()) {
            return null;
        }
        for (RecordComponent c : body.getClass().getRecordComponents()) {
            if (c.getName().equals("by") && c.getType() == String.class) {
                try {
                    return (String) c.getAccessor().invoke(body);
                } catch (ReflectiveOperationException e) {
                    return null;
                }
            }
        }
        return null;
    }

    /** The sheet the request is on: its {@code sheet} (or, under /api/sheets, {@code id}) path variable. */
    @SuppressWarnings("unchecked")
    private static String sheetId() {
        RequestAttributes attrs = RequestContextHolder.getRequestAttributes();
        if (!(attrs instanceof ServletRequestAttributes servlet)) {
            return null;
        }
        HttpServletRequest request = servlet.getRequest();
        Object vars = request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
        if (!(vars instanceof Map<?, ?> map)) {
            return null;
        }
        Object sheet = map.get("sheet");
        if (sheet == null) {
            sheet = map.get("id");
        }
        return sheet == null ? null : sheet.toString().trim();
    }
}
