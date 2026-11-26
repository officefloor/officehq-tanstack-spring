package net.officefloor.hq.app.voidreason;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import net.officefloor.hq.app.access.AccessService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheetId}/void-reasons")
public class VoidReasonController {

    public record VoidReasonRequest(@NotBlank @Size(max = 200) String reason, @NotBlank @Size(max = 200) String user) {
    }

    public record VoidReasonView(long id, String reason) {
        static VoidReasonView of(VoidReason r) {
            return new VoidReasonView(r.getId(), r.getReason());
        }
    }

    private final VoidReasonService service;
    private final AccessService access;

    public VoidReasonController(VoidReasonService service, AccessService access) {
        this.service = service;
        this.access = access;
    }

    /** The sheet's void reasons, in the order they were added. */
    @GetMapping
    public List<VoidReasonView> list(@PathVariable String sheetId) {
        return service.list(sheetId).stream().map(VoidReasonView::of).toList();
    }

    /** Add a void reason to the sheet. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public VoidReasonView add(@PathVariable String sheetId, @Valid @RequestBody VoidReasonRequest request) {
        access.requireEditor(sheetId, request.user());
        return VoidReasonView.of(service.add(sheetId, request.reason(), request.user()));
    }
}
