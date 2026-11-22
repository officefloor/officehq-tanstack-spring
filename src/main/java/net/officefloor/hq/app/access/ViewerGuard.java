package net.officefloor.hq.app.access;

import java.lang.reflect.Type;
import java.util.Map;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.mvc.method.annotation.RequestBodyAdviceAdapter;

/**
 * Refuses every change a viewer asks for. Each change on a sheet is a request whose body names the
 * user acting (a record with a {@code user} component) and whose path names the sheet ({@code
 * sheet}, or {@code id} under /api/sheets/{id}); when that user is a viewer on the sheet the request
 * is refused (403) before anything is read or written. Handlers marked {@link ViewerPasses} are let
 * through. A change on an archived sheet is refused (409) the same way, whoever asks.
 */
@ControllerAdvice
public class ViewerGuard extends RequestBodyAdviceAdapter {

    private final AccessService access;
    private final SheetService sheets;

    public ViewerGuard(AccessService access, SheetService sheets) {
        this.access = access;
        this.sheets = sheets;
    }

    @Override
    public boolean supports(MethodParameter parameter, Type targetType,
            Class<? extends HttpMessageConverter<?>> converterType) {
        return parameter.getParameterType().isRecord() && !parameter.hasMethodAnnotation(ViewerPasses.class);
    }

    @Override
    public Object afterBodyRead(Object body, HttpInputMessage inputMessage, MethodParameter parameter,
            Type targetType, Class<? extends HttpMessageConverter<?>> converterType) {
        String user = userOf(body);
        String sheet = sheetOf();
        if (user != null && sheet != null) {
            access.requireMayChange(sheet, user);
            sheets.requireNotArchived(sheet);
        }
        return body;
    }

    private static String userOf(Object body) {
        if (body == null || !body.getClass().isRecord()) {
            return null;
        }
        for (var c : body.getClass().getRecordComponents()) {
            if (c.getName().equals("user") && c.getType() == String.class) {
                try {
                    return (String) c.getAccessor().invoke(body);
                } catch (ReflectiveOperationException e) {
                    return null;
                }
            }
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private static String sheetOf() {
        RequestAttributes attrs = RequestContextHolder.getRequestAttributes();
        if (attrs == null) {
            return null;
        }
        Object vars = attrs.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE,
                RequestAttributes.SCOPE_REQUEST);
        if (!(vars instanceof Map<?, ?> map)) {
            return null;
        }
        Object sheet = map.get("sheet");
        if (sheet == null) {
            sheet = map.get("id");
        }
        return sheet == null ? null : sheet.toString().strip();
    }
}
