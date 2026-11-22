package net.officefloor.hq.app.grade;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import net.officefloor.hq.app.person.Grade;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheet}/grades")
@Validated
public class GradeController {

    /** Who retires the grade. */
    public record RetireRequest(@NotBlank @Size(max = 100) String user) {
    }

    private final GradeService service;

    public GradeController(GradeService service) {
        this.service = service;
    }

    /** Every grade with whether it is retired on the sheet. */
    @GetMapping
    public List<GradeService.GradeState> list(@PathVariable @NotBlank @Size(max = 100) String sheet) {
        return service.list(sheet);
    }

    /** Retires a grade; a grade already retired is refused. The grades as they now stand are returned. */
    @PostMapping("/{grade}/retire")
    public List<GradeService.GradeState> retire(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @PathVariable @NotNull Grade grade, @RequestBody @Valid RetireRequest request) {
        service.retire(sheet, request.user(), grade);
        return service.list(sheet);
    }
}
