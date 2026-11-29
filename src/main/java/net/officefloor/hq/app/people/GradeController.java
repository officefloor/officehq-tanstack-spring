package net.officefloor.hq.app.people;

import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.util.List;
import java.util.Set;
import net.officefloor.hq.app.session.CurrentUser;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The sheet's grades: each with whether it is retired, and the actions that add, retire and merge them. */
@RestController
@RequestMapping("/api/sheets/{sheet}/grades")
public class GradeController {

    public record GradeView(Grade grade, boolean retired) {}

    public record RetireForm(@NotNull Grade grade) {}

    public record AddForm(@NotNull String grade) {}

    public record MergeForm(@NotNull Grade from, @NotNull Grade into) {}

    /** How many people were given the other grade. */
    public record MergeResult(int changed) {}

    private static final String ID = "[A-Za-z0-9._-]{1,200}";

    private final GradeService service;

    public GradeController(GradeService service) {
        this.service = service;
    }

    @GetMapping
    public List<GradeView> list(@PathVariable @Pattern(regexp = ID) String sheet, HttpSession session) {
        CurrentUser.require(session);
        Set<Grade> retired = service.retired(sheet);
        return service.grades(sheet).stream().map(g -> new GradeView(g, retired.contains(g))).toList();
    }

    @PostMapping
    public GradeView add(@PathVariable @Pattern(regexp = ID) String sheet, @Valid @RequestBody AddForm body,
                         HttpSession session) {
        String user = CurrentUser.require(session);
        return new GradeView(service.add(sheet, user, body.grade()), false);
    }

    @PostMapping("/retire")
    public GradeView retire(@PathVariable @Pattern(regexp = ID) String sheet, @Valid @RequestBody RetireForm body,
                            HttpSession session) {
        String user = CurrentUser.require(session);
        return new GradeView(service.retire(sheet, user, body.grade()).getGrade(), true);
    }

    @PostMapping("/merge")
    public MergeResult merge(@PathVariable @Pattern(regexp = ID) String sheet, @Valid @RequestBody MergeForm body,
                             HttpSession session) {
        String user = CurrentUser.require(session);
        return new MergeResult(service.merge(sheet, user, body.from(), body.into()));
    }

    /** An add or retire that raced another for the same grade: refused, nothing written. */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<Void> refused(DataIntegrityViolationException e) {
        return ResponseEntity.status(HttpStatus.CONFLICT).build();
    }
}
