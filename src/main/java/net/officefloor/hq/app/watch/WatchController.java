package net.officefloor.hq.app.watch;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import net.officefloor.hq.app.history.AsOf;
import net.officefloor.hq.app.history.HistoryService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheetId}")
public class WatchController {

    public record WatchRequest(@NotBlank @Size(max = 200) String user, @NotNull Boolean on) {
    }

    public record WatchView(long personId, boolean watched) {
    }

    private final WatchService service;
    private final AsOf asOf;
    private final HistoryService history;

    public WatchController(WatchService service, AsOf asOf, HistoryService history) {
        this.service = service;
        this.asOf = asOf;
        this.history = history;
    }

    /** The ids of the people the user watches on the sheet. */
    @GetMapping("/watches")
    public List<Long> list(@PathVariable String sheetId, @RequestParam String user) {
        LocalDate day = asOf.date().orElse(null);
        if (day != null) {
            return history.listAsOf(sheetId.trim(), Watch.class, day).stream()
                    .filter(w -> w.getUserName().equals(user.trim()))
                    .sorted(Comparator.comparing(Watch::getId)).map(Watch::getPersonId).toList();
        }
        return service.watchedBy(sheetId.trim(), user.trim());
    }

    /** Start or stop watching a person; refused (409) when already so. */
    @PutMapping("/people/{personId}/watch")
    public WatchView set(@PathVariable String sheetId, @PathVariable long personId,
            @Valid @RequestBody WatchRequest request) {
        return new WatchView(personId, service.set(sheetId.trim(), request.user().trim(), personId, request.on()));
    }

    /** A concurrent watch that hit the unique index is refused like any other duplicate. */
    @ExceptionHandler(DataIntegrityViolationException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public void duplicate() {
    }
}
