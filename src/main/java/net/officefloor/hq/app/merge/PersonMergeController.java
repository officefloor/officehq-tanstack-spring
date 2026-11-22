package net.officefloor.hq.app.merge;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import net.officefloor.hq.app.rollup.RollupService;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheet}/people")
@Validated
public class PersonMergeController {

    /** A merge: who makes it, and the person merged into. */
    public record MergeRequest(@NotBlank @Size(max = 100) String user, Long into) {
    }

    /** An undo of a merge: who undoes it. */
    public record UndoRequest(@NotBlank @Size(max = 100) String user) {
    }

    private final PersonMergeService service;
    private final RollupService rollup;

    public PersonMergeController(PersonMergeService service, RollupService rollup) {
        this.service = service;
        this.rollup = rollup;
    }

    /** Merges the person into another; the merged person leaves the sheet. */
    @PostMapping("/{id}/merge")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void merge(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long id,
            @RequestBody @Valid MergeRequest request) {
        rollup.change(sheet, request.user(), () -> service.merge(sheet, request.user(), id, request.into()));
    }

    /** Undoes the last merge into the person; the merged person is back on the sheet. */
    @PostMapping("/{id}/merge/undo")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void undo(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long id,
            @RequestBody @Valid UndoRequest request) {
        rollup.change(sheet, request.user(), () -> service.undo(sheet, request.user(), id));
    }
}
