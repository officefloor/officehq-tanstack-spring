package net.officefloor.hq.app.person;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheetId}/people")
public class BulkGradeController {

    /** The selected people, by id, and the grade they get from a date (null: the sheet's today). */
    public record BulkGradeRequest(@NotBlank @Size(max = 200) String user,
            @NotNull @Size(max = 10000) List<@NotNull Long> ids,
            @NotNull @Pattern(regexp = "[A-Z]{1,3}") String grade,
            LocalDate from) {
    }

    private final BulkGradeService service;

    public BulkGradeController(BulkGradeService service) {
        this.service = service;
    }

    /** Give every selected person the grade from the date, in list order; answers how many were changed. */
    @PostMapping("/bulk-grade")
    public BulkGradeService.Result grade(@PathVariable String sheetId, @Valid @RequestBody BulkGradeRequest request) {
        return service.grade(sheetId.trim(), request.user().trim(), request.ids(), request.grade(), request.from());
    }
}
