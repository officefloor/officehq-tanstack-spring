package net.officefloor.hq.app.role;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Marks a changing request a viewer still makes: loading a sheet (which changes nothing), or a
 *  bulk or generate action, which goes through for a viewer with nothing done (its service reports
 *  every selected item refused). Every other changing request by a viewer is refused by
 *  {@link ViewerGuard}. The same requests pass {@link ArchiveGuard} on an archived sheet, where a
 *  bulk action likewise reports every selected item refused. */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface ViewerPasses {}
