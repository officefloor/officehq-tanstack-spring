package net.officefloor.hq.app.watch;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Who the signed-in user watches on a sheet: list them, start or stop watching a person. */
@RestController
@RequestMapping("/api/sheets/{sheetId}")
public class WatchController {

    /** Start ({@code on}) or stop watching, as {@code user}. */
    public record WatchForm(@NotNull Boolean on, @NotBlank @Size(max = 100) String user) {}

    private final WatchService service;

    public WatchController(WatchService service) {
        this.service = service;
    }

    /** The ids of the people {@code user} watches. */
    @GetMapping("/watches")
    public List<Long> list(@PathVariable String sheetId, @RequestParam String user) {
        return service.watched(sheetId, user);
    }

    @PostMapping("/people/{personId}/watch")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void watch(@PathVariable String sheetId, @PathVariable Long personId, @Valid @RequestBody WatchForm form) {
        service.watch(sheetId, form.user(), personId, form.on());
    }

    /** Two starts at once by the same user: the second is refused. */
    @ExceptionHandler(DataIntegrityViolationException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public void alreadyWatching() {}
}
