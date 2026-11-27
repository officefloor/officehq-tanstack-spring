package net.officefloor.hq.app.voidreason;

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
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheet}/void-reasons")
@Validated
public class VoidReasonController {

    /** A void reason as the screen shows it. */
    public record VoidReasonView(Long id, String reason) {
        static VoidReasonView of(VoidReason r) {
            return new VoidReasonView(r.getId(), r.getReason());
        }
    }

    /** The add-reason form: the reason's text (blank is refused by the service). */
    public record VoidReasonForm(@NotNull @Size(max = 200) String reason, @NotBlank @Size(max = 100) String by) {
    }

    private final VoidReasonService service;

    public VoidReasonController(VoidReasonService service) {
        this.service = service;
    }

    @GetMapping
    public List<VoidReasonView> list(@PathVariable @NotBlank @Size(max = 100) String sheet) {
        return service.list(sheet.trim()).stream().map(VoidReasonView::of).toList();
    }

    @PostMapping
    public VoidReasonView add(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @Valid @RequestBody VoidReasonForm body) {
        return VoidReasonView.of(service.add(sheet.trim(), body.reason(), body.by().trim()));
    }
}
