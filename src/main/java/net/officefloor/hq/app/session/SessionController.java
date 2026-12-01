package net.officefloor.hq.app.session;

import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Sign-in by name (no password) and who is signed in. */
@RestController
@RequestMapping("/api/session")
public class SessionController {

    private final CurrentUser currentUser;

    public SessionController(CurrentUser currentUser) {
        this.currentUser = currentUser;
    }

    @GetMapping
    public SessionView get(HttpSession session) {
        return new SessionView(currentUser.find(session));
    }

    @PostMapping
    public SessionView signIn(@Valid @RequestBody SignInRequest request, HttpSession session) {
        String name = request.name().trim();
        currentUser.signIn(session, name);
        return new SessionView(name);
    }
}
