package net.officefloor.hq.app.person;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheetId}/grades")
public class GradeMergeController {

    /** The grade merged and the grade its people are given. */
    public record MergeRequest(@NotBlank @Size(max = 200) String user, @NotNull @Size(max = 20) String from,
            @NotNull @Size(max = 20) String into) {
    }

    private final GradeMergeService service;

    public GradeMergeController(GradeMergeService service) {
        this.service = service;
    }

    /** Merge a grade into another; answers how many people were given the other grade. */
    @PostMapping("/merge")
    public GradeMergeService.Result merge(@PathVariable String sheetId, @Valid @RequestBody MergeRequest request) {
        return service.merge(sheetId.trim(), request.user().trim(), request.from(), request.into());
    }
}
