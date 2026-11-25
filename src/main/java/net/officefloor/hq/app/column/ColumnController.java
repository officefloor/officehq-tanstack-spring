package net.officefloor.hq.app.column;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.List;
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

/** The columns of the people list the signed-in user has switched off on their screen. */
@RestController
// Under /api/users, not /api/sheets: a screen choice, made even while the sheet is shown as of a date.
@RequestMapping("/api/users/{user}/sheets/{sheetId}/columns")
public class ColumnController {

    /** Show ({@code shown}) or switch off {@code column}. */
    public record ColumnForm(@NotBlank String column, @NotNull Boolean shown) {}

    private final ColumnService service;

    public ColumnController(ColumnService service) {
        this.service = service;
    }

    /** The columns {@code user} has switched off. */
    @GetMapping
    public List<String> hidden(@PathVariable String user, @PathVariable String sheetId) {
        return service.hidden(sheetId, user);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void choose(@PathVariable String user, @PathVariable String sheetId, @Valid @RequestBody ColumnForm form) {
        service.choose(sheetId, user, form.column(), form.shown());
    }

    /** A column not offered is refused (400). */
    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public void unknownColumn() {}

    /** The same column switched off twice at once: the second is refused. */
    @ExceptionHandler(DataIntegrityViolationException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public void alreadyHidden() {}
}
