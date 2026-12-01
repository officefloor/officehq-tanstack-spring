package net.officefloor.hq.app.session;

import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/**
 * The signed-in name, held in the HTTP session. A feature that needs to know who acts (for
 * {@code by=<user>} in an audit record, say) asks this bean.
 */
@Component
public class CurrentUser {

    static final String ATTRIBUTE = "officehq.user";

    /** The signed-in name, or null when no one is signed in. */
    public String find(HttpSession session) {
        return (String) session.getAttribute(ATTRIBUTE);
    }

    /** The signed-in name; 401 when no one is signed in. */
    public String require(HttpSession session) {
        String user = find(session);
        if (user == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "not signed in");
        }
        return user;
    }

    void signIn(HttpSession session, String name) {
        session.setAttribute(ATTRIBUTE, name);
    }
}
