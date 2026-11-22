package net.officefloor.hq.app.voidreason;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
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
@RequestMapping("/api/sheets/{sheet}/void-reasons")
@Validated
public class VoidReasonController {

    /** Who adds the reason, and the reason. */
    public record VoidReasonRequest(@NotBlank @Size(max = 100) String user, @Size(max = 100) String reason) {
    }

    private final VoidReasonService service;

    public VoidReasonController(VoidReasonService service) {
        this.service = service;
    }

    /** The sheet's void reasons, in the order they were added. */
    @GetMapping
    public List<String> list(@PathVariable @NotBlank @Size(max = 100) String sheet) {
        return service.list(sheet);
    }

    /** Adds a reason to the sheet's void reasons; the list as it now stands is returned. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public List<String> add(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @RequestBody @Valid VoidReasonRequest request) {
        service.add(sheet, request.user(), request.reason());
        return service.list(sheet);
    }
}
