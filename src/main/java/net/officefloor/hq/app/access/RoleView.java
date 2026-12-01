package net.officefloor.hq.app.access;

/** A user's role as the screen sees it: clerk or steward. */
public record RoleView(String user, String role) {

    static RoleView of(SheetRole role) {
        return new RoleView(role.getUser(), role.getRole().label());
    }
}
