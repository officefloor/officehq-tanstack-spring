package net.officefloor.hq.app.crew;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheet}/crews")
@Validated
public class CrewController {

    /** Who adds the crew, its name and its lead. */
    public record CrewRequest(@NotBlank @Size(max = 100) String user, @Size(max = 100) String name, Long leadId) {
    }

    /** Who adds the member, and the person. */
    public record CrewMemberRequest(@NotBlank @Size(max = 100) String user, Long personId) {
    }

    private final CrewService service;
    private final CrewVisibilityService visibility;
    private final net.officefloor.hq.app.rollup.RollupService rollup;

    public CrewController(CrewService service, CrewVisibilityService visibility,
            net.officefloor.hq.app.rollup.RollupService rollup) {
        this.service = service;
        this.rollup = rollup;
        this.visibility = visibility;
    }

    /** The people the user sees on the people list: everyone, unless the user is restricted. */
    @GetMapping("/visible-to/{name}")
    public CrewVisibilityService.VisibleView visibleTo(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @PathVariable @NotBlank @Size(max = 100) String name) {
        return visibility.visibleTo(sheet, name);
    }

    /** The sheet's crews with their leads and members. */
    @GetMapping
    public List<CrewService.CrewView> list(@PathVariable @NotBlank @Size(max = 100) String sheet) {
        return service.list(sheet);
    }

    /** Adds a crew; the crews as they now stand are returned. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public List<CrewService.CrewView> add(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @RequestBody @Valid CrewRequest request) {
        rollup.change(sheet, request.user(), () -> {
            service.add(sheet, request.user(), request.name(), request.leadId());
            return null;
        });
        return service.list(sheet);
    }

    /** Adds a member to a crew; the crews as they now stand are returned. */
    @PostMapping("/{crew}/members")
    @ResponseStatus(HttpStatus.CREATED)
    public List<CrewService.CrewView> addMember(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @PathVariable @NotBlank @Size(max = 100) String crew, @RequestBody @Valid CrewMemberRequest request) {
        rollup.change(sheet, request.user(), () -> {
            service.addMember(sheet, request.user(), crew, request.personId());
            return null;
        });
        return service.list(sheet);
    }
}
