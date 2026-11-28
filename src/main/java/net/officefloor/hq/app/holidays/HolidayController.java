package net.officefloor.hq.app.holidays;

import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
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
import org.springframework.web.server.ResponseStatusException;

/** The sheet's holidays: added from the screen, each a date. */
@RestController
@RequestMapping("/api/sheets/{sheet}/holidays")
public class HolidayController {

    /** A holiday as the screen shows it, its date as YYYY-MM-DD. */
    public record HolidayView(long id, String date) {
        static HolidayView of(Holiday h) {
            return new HolidayView(h.getId(), h.getDate().toString());
        }
    }

    public record HolidayForm(@NotNull @Pattern(regexp = "\\s*\\d{4}-\\d{2}-\\d{2}\\s*") String date) {
        LocalDate dateValue() {
            try {
                return LocalDate.parse(date.trim());
            } catch (DateTimeParseException e) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "not a date");
            }
        }
    }

    private static final String ID = "[A-Za-z0-9._-]{1,200}";

    private final HolidayService service;

    public HolidayController(HolidayService service) {
        this.service = service;
    }

    @GetMapping
    public List<HolidayView> list(@PathVariable @Pattern(regexp = ID) String sheet, HttpSession session) {
        CurrentUser.require(session);
        return service.list(sheet).stream().map(HolidayView::of).toList();
    }

    @PostMapping
    public HolidayView add(@PathVariable @Pattern(regexp = ID) String sheet, @Valid @RequestBody HolidayForm body,
                           HttpSession session) {
        String user = CurrentUser.require(session);
        return HolidayView.of(service.add(sheet, user, body.dateValue()));
    }

    /** An add that raced another to the same date: refused, nothing written. */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<Void> refused(DataIntegrityViolationException e) {
        return ResponseEntity.status(HttpStatus.CONFLICT).build();
    }
}
