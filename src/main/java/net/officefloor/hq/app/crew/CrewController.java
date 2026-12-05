package net.officefloor.hq.app.crew;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The crews on a sheet and their members. The signed-in name travels in the X-User header. */
@RestController
@RequestMapping("/api/sheets/{sheetId}/crews")
@Validated
public class CrewController {

    /** A crew as the form submits it: its name (trimmed by the server) and its lead. */
    public record CrewRequest(@NotBlank @Size(max = 1000) String name, @NotNull Long leadId) {
    }

    /** A member as the crew's row submits it. */
    public record MemberRequest(@NotNull Long personId) {
    }

    /** A crew as the screen gets it back once added. */
    public record CrewView(long id, String name) {
    }

    private final CrewService service;

    public CrewController(CrewService service) {
        this.service = service;
    }

    @GetMapping
    public List<CrewService.CrewSummary> list(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @RequestHeader(name = "X-User", defaultValue = "") String user) {
        return service.list(sheetId, userOf(user));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CrewView add(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @RequestHeader(name = "X-User", defaultValue = "") String user,
            @RequestBody @Valid CrewRequest request) {
        Crew saved = service.add(sheetId, userOf(user), request.name(), request.leadId());
        return new CrewView(saved.getId(), saved.getName());
    }

    @PostMapping("/{crewId}/members")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void addMember(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @PathVariable long crewId,
            @RequestHeader(name = "X-User", defaultValue = "") String user,
            @RequestBody @Valid MemberRequest request) {
        service.addMember(sheetId, userOf(user), crewId, request.personId());
    }

    private static String userOf(String user) {
        return user.isBlank() ? "?" : user.trim();
    }
}
