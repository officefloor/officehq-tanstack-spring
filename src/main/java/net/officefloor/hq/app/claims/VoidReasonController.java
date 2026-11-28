package net.officefloor.hq.app.claims;

import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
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

/** The sheet's void reasons: added from the screen, each a text on the sheet at most once. */
@RestController
@RequestMapping("/api/sheets/{sheet}/void-reasons")
public class VoidReasonController {

    public record VoidReasonForm(@Size(max = 200) String reason) {}

    private static final String ID = "[A-Za-z0-9._-]{1,200}";

    private final VoidReasonService service;

    public VoidReasonController(VoidReasonService service) {
        this.service = service;
    }

    @GetMapping
    public List<String> list(@PathVariable @Pattern(regexp = ID) String sheet, HttpSession session) {
        CurrentUser.require(session);
        return service.list(sheet);
    }

    @PostMapping
    public List<String> add(@PathVariable @Pattern(regexp = ID) String sheet, @Valid @RequestBody VoidReasonForm body,
                            HttpSession session) {
        service.add(sheet, CurrentUser.require(session), body.reason());
        return service.list(sheet);
    }

    /** An add that raced another to the same reason: refused, nothing written. */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<Void> refused(DataIntegrityViolationException e) {
        return ResponseEntity.status(HttpStatus.CONFLICT).build();
    }
}
