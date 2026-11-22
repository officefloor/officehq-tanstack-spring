package net.officefloor.hq.app.patron;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.LinkedHashMap;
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

    /** A patron's id and share (out of 100.00, two places) of the person's backing. */
    public record PatronShareView(Long patronId, String share) {
    }

    /** Each person's patrons with their shares, by person id, in the order named; a person with none is left out. */
    @GetMapping("/patrons")
    public Map<Long, List<PatronShareView>> list(@PathVariable @NotBlank @Size(max = 100) String sheet) {
        return shown(service.list(sheet));
    }

    /** Names a patron for the person. */
    @PostMapping("/people/{personId}/patrons")
    @ResponseStatus(HttpStatus.CREATED)
    public List<PatronShareView> add(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long personId,
            @RequestBody @Valid PatronRequest request) {
        rollup.change(sheet, request.user(), () -> service.add(sheet, request.user(), personId, request.patronId()));
        return shown(service.list(sheet)).getOrDefault(personId, List.of());
    }

    private static Map<Long, List<PatronShareView>> shown(Map<Long, List<PatronService.PatronShare>> shares) {
        Map<Long, List<PatronShareView>> out = new LinkedHashMap<>();
        shares.forEach((person, list) -> out.put(person,
                list.stream().map(s -> new PatronShareView(s.patronId(), s.share().toPlainString())).toList()));
        return out;
    }
}
