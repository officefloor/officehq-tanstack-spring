package net.officefloor.hq.app.watch;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The people the signed-in user (X-User header) watches on a sheet. */
@RestController
@RequestMapping("/api/sheets/{sheetId}")
@Validated
public class WatchController {

    /** Whether the user is to watch the person. */
    public record WatchRequest(@NotNull Boolean watched) {
    }

    /** Whether the user now watches the person. */
    public record WatchState(long personId, boolean watched) {
    }

    private final WatchService service;

    public WatchController(WatchService service) {
        this.service = service;
    }

    /** The ids of the people the signed-in user watches. */
    @GetMapping("/watches")
    public List<Long> list(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @RequestHeader(name = "X-User", defaultValue = "") String user) {
        return service.watched(sheetId, userOf(user));
    }

    /** Start or stop watching the person. */
    @PutMapping("/people/{personId}/watch")
    public WatchState watch(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @PathVariable long personId,
            @RequestHeader(name = "X-User", defaultValue = "") String user,
            @RequestBody @Valid WatchRequest request) {
        return new WatchState(personId, service.watch(sheetId, userOf(user), personId, request.watched()));
    }

    private static String userOf(String user) {
        return user.isBlank() ? "?" : user.trim();
    }
}
