package net.officefloor.hq.app.role;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a handler a viewer's request still goes through to: a bulk or generate action, which for a
 * viewer does nothing and reports every selected item refused. Every other change by a viewer is
 * refused by {@link ViewerGuard}.
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface ViewerGoesThrough {
}
