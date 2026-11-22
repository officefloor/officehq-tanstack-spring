package net.officefloor.hq.app.watch;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheet}")
@Validated
public class WatchController {

    /** Who asks, and whether they start (true) or stop (false) watching. */
    public record WatchRequest(@NotBlank @Size(max = 100) String user, @NotNull Boolean watched) {
    }

    private final WatchService service;

    public WatchController(WatchService service) {
        this.service = service;
    }

    /** The ids of the people the user watches on the sheet. */
    @GetMapping("/watches")
    public List<Long> list(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @RequestParam @NotBlank @Size(max = 100) String user) {
        return service.watched(sheet, user);
    }

    /** Starts or stops the user watching the person; returns the people the user now watches. */
    @PostMapping("/people/{personId}/watch")
    public List<Long> watch(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long personId,
            @RequestBody @Valid WatchRequest request) {
        service.watch(sheet, request.user(), personId, request.watched());
        return service.watched(sheet, request.user());
    }
}
