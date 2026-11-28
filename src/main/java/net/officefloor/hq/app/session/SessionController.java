package net.officefloor.hq.app.session;

import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Sign-in by name (no password). The signed-in name is held in the HTTP session, so each browser
 * has its own user.
 */
@RestController
@RequestMapping("/api/session")
public class SessionController {

    public record SignIn(@NotBlank @Size(max = 200) String name) {}

    public record SessionView(String user) {}

    @GetMapping
    public SessionView current(HttpSession session) {
        return new SessionView(CurrentUser.of(session));
    }

    @PostMapping
    public SessionView signIn(@Valid @RequestBody SignIn body, HttpSession session) {
        String name = body.name().trim();
        session.setAttribute(CurrentUser.ATTRIBUTE, name);
        return new SessionView(name);
    }

    @DeleteMapping
    public SessionView signOut(HttpSession session) {
        session.invalidate();
        return new SessionView(null);
    }
}
