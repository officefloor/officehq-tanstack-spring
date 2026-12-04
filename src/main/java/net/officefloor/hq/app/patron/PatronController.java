package net.officefloor.hq.app.patron;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The patrons people on a sheet have named. The signed-in name travels in the X-User header. */
@RestController
@RequestMapping("/api/sheets/{sheetId}")
@Validated
public class PatronController {

    /** A patron to add: the id of another person on the sheet. */
    public record PatronRequest(@NotNull Long patronId) {
    }

    private final PatronService service;

    public PatronController(PatronService service) {
        this.service = service;
    }

    /** Every person-patron link on the sheet. */
    @GetMapping("/patrons")
    public List<PatronService.Link> list(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @RequestHeader(name = "X-User", defaultValue = "") String user) {
        return service.list(sheetId, userOf(user));
    }

    /** Name a patron for the person; refused (409) for themselves or a patron they already have. */
    @PostMapping("/people/{personId}/patrons")
    public PatronService.Link add(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @PathVariable long personId,
            @RequestHeader(name = "X-User", defaultValue = "") String user,
            @RequestBody @Valid PatronRequest request) {
        return service.add(sheetId, userOf(user), personId, request.patronId());
    }

    private static String userOf(String user) {
        return user.isBlank() ? "?" : user.trim();
    }
}
