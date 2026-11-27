package net.officefloor.hq.app.person;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Watching people: per user, each user sees and changes only their own watches. */
@RestController
@RequestMapping("/api/sheets/{sheet}")
@Validated
public class WatchController {

    /** Start (watched true) or stop watching the person, as the user taking it. */
    public record WatchForm(@NotNull Boolean watched, @NotBlank @Size(max = 100) String by) {
    }

    public record WatchView(Long personId, boolean watched) {
    }

    private final WatchService service;

    public WatchController(WatchService service) {
        this.service = service;
    }

    /** The ids of the people the user watches on the sheet. */
    @GetMapping("/watches")
    public List<Long> watched(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @RequestParam @NotBlank @Size(max = 100) String user) {
        return service.watchedBy(sheet.trim(), user.trim()).stream().sorted().toList();
    }

    @PutMapping("/people/{id}/watch")
    public WatchView watch(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long id,
            @Valid @RequestBody WatchForm body) {
        return new WatchView(id, service.watch(sheet.trim(), id, body.watched(), body.by().trim()));
    }
}
