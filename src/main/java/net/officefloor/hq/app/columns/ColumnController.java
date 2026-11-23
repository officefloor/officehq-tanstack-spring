package net.officefloor.hq.app.columns;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheetId}/columns")
public class ColumnController {

    public record ColumnRequest(@NotBlank @Size(max = 200) String user, @NotBlank @Size(max = 64) String column,
            @NotNull Boolean shown) {
    }

    public record ColumnsView(List<String> hidden) {
    }

    private final ColumnService service;

    public ColumnController(ColumnService service) {
        this.service = service;
    }

    /** The people-list columns the signed-in user has switched off on the sheet. */
    @GetMapping
    public ColumnsView get(@PathVariable String sheetId, @RequestParam String user) {
        return new ColumnsView(service.hiddenOf(sheetId.trim(), user.trim()));
    }

    /** Switch one column on or off for the user on the sheet. */
    @PutMapping
    public ColumnsView set(@PathVariable String sheetId, @Valid @RequestBody ColumnRequest request) {
        return new ColumnsView(service.set(sheetId.trim(), request.user().trim(), request.column().trim(),
                request.shown()));
    }
}
