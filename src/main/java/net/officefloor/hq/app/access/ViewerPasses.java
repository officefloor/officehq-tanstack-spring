package net.officefloor.hq.app.access;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a request handler a viewer may call: loading a sheet (which changes nothing), or a bulk or
 * generate action, which for a viewer goes through with nothing done and every selected item
 * refused. Every other handler taking a request body is refused for a viewer by {@link ViewerGuard}.
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface ViewerPasses {
}
