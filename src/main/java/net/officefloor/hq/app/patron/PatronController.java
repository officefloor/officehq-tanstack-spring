package net.officefloor.hq.app.patron;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.rollup.RollupService;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheet}")
@Validated
public class PatronController {

    /** Who names the patron, and which person on the sheet it is. */
    public record PatronRequest(@NotBlank @Size(max = 100) String user, @NotNull Long patronId) {
    }

    private final PatronService service;
    private final RollupService rollup;

    public PatronController(PatronService service, RollupService rollup) {
        this.service = service;
        this.rollup = rollup;
    }

    /** Each person's patrons' ids, by person id; a person with none is left out. */
    @GetMapping("/patrons")
    public Map<Long, List<Long>> list(@PathVariable @NotBlank @Size(max = 100) String sheet) {
        return service.list(sheet);
    }

    /** Names a patron for the person. */
    @PostMapping("/people/{personId}/patrons")
    @ResponseStatus(HttpStatus.CREATED)
    public List<Long> add(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long personId,
            @RequestBody @Valid PatronRequest request) {
        rollup.change(sheet, request.user(), () -> service.add(sheet, request.user(), personId, request.patronId()));
        return service.list(sheet).getOrDefault(personId, List.of());
    }
}
