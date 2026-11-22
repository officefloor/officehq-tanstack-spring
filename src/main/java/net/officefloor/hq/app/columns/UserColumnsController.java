package net.officefloor.hq.app.columns;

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
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/users/{user}/sheets/{sheet}/columns")
@Validated
public class UserColumnsController {

    /** The people-list columns the user's screen does not show. */
    public record ColumnsView(@NotNull List<@NotBlank @Size(max = 40) String> hidden) {
    }

    private final UserColumnsService service;

    public UserColumnsController(UserColumnsService service) {
        this.service = service;
    }

    @GetMapping
    public ColumnsView get(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @PathVariable @NotBlank @Size(max = 100) String user) {
        return new ColumnsView(service.hidden(sheet, user));
    }

    @PutMapping
    public ColumnsView save(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @PathVariable @NotBlank @Size(max = 100) String user, @RequestBody @Valid ColumnsView request) {
        return new ColumnsView(service.save(sheet, user, request.hidden()));
    }
}
