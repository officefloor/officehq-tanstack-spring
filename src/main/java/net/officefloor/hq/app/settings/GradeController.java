package net.officefloor.hq.app.settings;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** A sheet's grades and whether each is retired. The signed-in name travels in the X-User header. */
@RestController
@RequestMapping("/api/sheets/{sheetId}/grades")
@Validated
public class GradeController {

    /** A grade as the screen shows it. */
    public record GradeView(String grade, boolean retired) {
    }

    private final SettingsService service;

    public GradeController(SettingsService service) {
        this.service = service;
    }

    @GetMapping
    public List<GradeView> grades(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @RequestHeader(name = "X-User", defaultValue = "") String user) {
        return service.gradesRetired(sheetId, userOf(user)).entrySet().stream()
                .map(e -> new GradeView(e.getKey(), e.getValue())).toList();
    }

    /** Retire one of the sheet's grades; one already retired is refused (409). */
    @PutMapping("/{grade}/retired")
    public List<GradeView> retire(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @PathVariable @NotBlank @Size(max = 10) String grade,
            @RequestHeader(name = "X-User", defaultValue = "") String user) {
        String u = userOf(user);
        service.retireGrade(sheetId, u, grade.trim());
        return grades(sheetId, user);
    }

    /** A grade to add: its code. */
    public record GradeRequest(@Size(max = 100) String grade) {
    }

    /** Add a grade (one to three capital letters, not yet a grade): anything else is refused (400 or 409). */
    @PostMapping
    public List<GradeView> add(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @RequestHeader(name = "X-User", defaultValue = "") String user,
            @RequestBody @Valid GradeRequest request) {
        service.addGrade(sheetId, userOf(user), request.grade());
        return grades(sheetId, user);
    }

    private static String userOf(String user) {
        return user == null || user.isBlank() ? "?" : user.trim();
    }
}
