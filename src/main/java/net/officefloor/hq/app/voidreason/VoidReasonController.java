package net.officefloor.hq.app.voidreason;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import net.officefloor.hq.app.role.RoleService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The sheet's void reasons: list them, and add one. */
@RestController
@RequestMapping("/api/sheets/{sheetId}/void-reasons")
public class VoidReasonController {

    public record VoidReasonForm(@NotBlank @Size(max = 200) String reason, @NotBlank @Size(max = 100) String user) {}

    public record VoidReasonView(Long id, String reason) {
        static VoidReasonView of(VoidReason r) {
            return new VoidReasonView(r.getId(), r.getReason());
        }
    }

    private final VoidReasonService service;
    private final RoleService roles;

    public VoidReasonController(VoidReasonService service, RoleService roles) {
        this.service = service;
        this.roles = roles;
    }

    @GetMapping
    public List<VoidReasonView> list(@PathVariable String sheetId) {
        return service.list(sheetId).stream().map(VoidReasonView::of).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public VoidReasonView add(@PathVariable String sheetId, @Valid @RequestBody VoidReasonForm form) {
        roles.requireEditor(sheetId, form.user());
        return VoidReasonView.of(service.add(sheetId, form.user(), form.reason()));
    }

    /** The same reason added twice at once by two users: the second is refused like any repeat. */
    @ExceptionHandler(DataIntegrityViolationException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public void alreadyAdded() {}
}
