package net.officefloor.hq.app.bulk;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import net.officefloor.hq.app.access.ViewerPasses;
import net.officefloor.hq.app.person.Grade;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheet}")
@Validated
public class BulkGradeController {

    /** Who grades the people, the grade, from when (blank: the sheet's today), and the ids selected. */
    public record BulkGradeRequest(@NotBlank @Size(max = 100) String user, @NotNull Grade grade, LocalDate from,
            @NotNull @Size(max = 10000) List<@NotNull Long> ids) {
    }

    private final BulkGradeService service;

    public BulkGradeController(BulkGradeService service) {
        this.service = service;
    }

    /** Gives each selected person the grade from the date; reports how many were changed. */
    @ViewerPasses
    @PostMapping("/people/bulk-grade")
    public BulkGradeService.Result grade(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @RequestBody @Valid BulkGradeRequest request) {
        return service.grade(sheet, request.user(), request.grade(), request.from(), request.ids());
    }
}
