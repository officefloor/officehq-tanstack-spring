package net.officefloor.hq.app.settings;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a bulk or generate endpoint a viewer's press goes through: it does nothing and reports
 * every selected item refused, rather than being refused with an error by {@link ViewerGuard}.
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface ViewerCounts {
}
