package net.officefloor.hq.app.session;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Sign-in: a name, no password. The server only checks the name is usable. */
@RestController
@RequestMapping("/api/session")
public class SessionController {

    public record SignInRequest(@NotBlank @Size(max = 200) String name) {
    }

    public record SignedIn(String name) {
    }

    @PostMapping("/signin")
    public SignedIn signIn(@Valid @RequestBody SignInRequest request) {
        return new SignedIn(request.name().trim());
    }
}
