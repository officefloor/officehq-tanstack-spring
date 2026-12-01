package net.officefloor.hq.app.person;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class GradeMergeController {

    public record MergeRequest(@NotBlank @Size(max = 200) String user, @NotNull @Size(max = 10) String from,
            @NotNull @Size(max = 10) String into) {
    }

    /** The merge done: the grades and how many people were moved. */
    public record MergeView(String from, String into, int moved) {
    }

    private final GradeMergeService service;

    public GradeMergeController(GradeMergeService service) {
        this.service = service;
    }

    @PostMapping("/api/sheets/{sheetId}/grades/merge")
    public MergeView merge(@PathVariable String sheetId, @Valid @RequestBody MergeRequest request) {
        int moved = service.merge(sheetId.trim(), request.user().trim(), request.from(), request.into());
        return new MergeView(request.from().trim().toUpperCase(), request.into().trim().toUpperCase(), moved);
    }
}
