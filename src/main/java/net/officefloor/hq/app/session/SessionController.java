package net.officefloor.hq.app.session;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Sign-in: a person signs in by typing a name; there is no password. The server checks the name
 * and returns it as it will be shown. The client then sends it as the {@code X-User} header.
 */
@RestController
@RequestMapping("/api/session")
public class SessionController {

    public record SignIn(@NotBlank @Size(max = 100) String name) {}

    public record User(String name) {}

    @PostMapping
    public User signIn(@Valid @RequestBody SignIn body) {
        return new User(body.name().trim());
    }
}
