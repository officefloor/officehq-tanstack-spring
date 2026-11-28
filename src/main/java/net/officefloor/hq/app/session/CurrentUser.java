package net.officefloor.hq.app.session;

import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** The signed-in name held in the HTTP session. */
public final class CurrentUser {

    static final String ATTRIBUTE = "user";

    private CurrentUser() {}

    /** The signed-in name, or null when no one is signed in. */
    public static String of(HttpSession session) {
        Object user = session.getAttribute(ATTRIBUTE);
        return user instanceof String s ? s : null;
    }

    /** The signed-in name; 401 when no one is signed in. */
    public static String require(HttpSession session) {
        String user = of(session);
        if (user == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "sign in first");
        }
        return user;
    }
}
