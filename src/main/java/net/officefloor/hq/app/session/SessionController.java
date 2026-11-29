package net.officefloor.hq.app.session;

import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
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

    /** Who is signed in, and the locale the screen shows them figures in. */
    public record SessionView(String user, String locale, List<String> hiddenColumns) {}

    public record ColumnForm(@NotNull Boolean shown) {}

    public record LocaleForm(@NotNull @Pattern(regexp = "en|de") String locale) {}

    private final UserLocaleService locales;
    private final UserColumnsService columns;

    public SessionController(UserLocaleService locales, UserColumnsService columns) {
        this.locales = locales;
        this.columns = columns;
    }

    private SessionView view(String user) {
        return new SessionView(user, locales.of(user), columns.hidden(user));
    }

    /** Switch one people-list column on or off on the signed-in user's screen (saved per user; display only, no audit record). */
    @PutMapping("/columns/{column}")
    public SessionView setColumn(@PathVariable String column, @Valid @RequestBody ColumnForm body, HttpSession session) {
        String user = CurrentUser.require(session);
        if (!UserColumnsService.COLUMNS.contains(column)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "no such column");
        }
        columns.set(user, column, body.shown());
        return view(user);
    }

    @GetMapping
    public SessionView current(HttpSession session) {
        return view(CurrentUser.of(session));
    }

    /** Choose the signed-in user's locale (saved per user; display only, no audit record). */
    @PutMapping("/locale")
    public SessionView setLocale(@Valid @RequestBody LocaleForm body, HttpSession session) {
        String user = CurrentUser.require(session);
        locales.set(user, body.locale());
        return view(user);
    }

    @PostMapping
    public SessionView signIn(@Valid @RequestBody SignIn body, HttpSession session) {
        String name = body.name().trim();
        session.setAttribute(CurrentUser.ATTRIBUTE, name);
        return view(name);
    }

    @DeleteMapping
    public SessionView signOut(HttpSession session) {
        session.invalidate();
        return view(null);
    }
}
