package net.officefloor.hq.app.claim;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheetId}/void-reasons")
public class VoidReasonController {

    /** A reason to add, by the signed-in user; blank is refused by the service (with the list's error). */
    public record VoidReasonRequest(@NotBlank @Size(max = 200) String user, @Size(max = 200) String reason) {
    }

    /** A reason on the list. */
    public record VoidReasonView(String reason) {
    }

    private final VoidReasonService service;

    public VoidReasonController(VoidReasonService service) {
        this.service = service;
    }

    @GetMapping
    public List<String> list(@PathVariable String sheetId) {
        return service.list(sheetId.trim());
    }

    @PostMapping
    public VoidReasonView add(@PathVariable String sheetId, @Valid @RequestBody VoidReasonRequest request) {
        return new VoidReasonView(service.add(sheetId.trim(), request.user().trim(), request.reason()));
    }
}
