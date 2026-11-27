package net.officefloor.hq.app.clone;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** A steward clones the sheet to another id never used. */
@RestController
@RequestMapping("/api/sheets/{sheet}/clone")
@Validated
public class SheetCloneController {

    /** The clone form: the id of the sheet to clone to, and who is acting. */
    public record CloneForm(@Size(max = 100) String toSheet, @NotBlank @Size(max = 100) String by) {
    }

    /** What a clone made: the id of the clone. */
    public record CloneResult(String to) {
    }

    private final SheetCloneService service;

    public SheetCloneController(SheetCloneService service) {
        this.service = service;
    }

    @PostMapping
    public CloneResult cloneSheet(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @Valid @RequestBody CloneForm body) {
        String to = body.toSheet() == null ? "" : body.toSheet().trim();
        service.cloneSheet(sheet.trim(), to, body.by().trim());
        return new CloneResult(to);
    }
}
