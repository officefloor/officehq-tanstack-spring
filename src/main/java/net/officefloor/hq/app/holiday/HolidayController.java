package net.officefloor.hq.app.holiday;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import net.officefloor.hq.app.role.RoleService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The sheet's holidays: list them, and add one. */
@RestController
@RequestMapping("/api/sheets/{sheetId}/holidays")
public class HolidayController {

    public record HolidayForm(@NotNull LocalDate date, @NotBlank @Size(max = 100) String user) {}

    public record HolidayView(Long id, LocalDate date) {
        static HolidayView of(Holiday h) {
            return new HolidayView(h.getId(), h.getDate());
        }
    }

    private final HolidayService service;
    private final RoleService roles;

    public HolidayController(HolidayService service, RoleService roles) {
        this.service = service;
        this.roles = roles;
    }

    @GetMapping
    public List<HolidayView> list(@PathVariable String sheetId) {
        return service.list(sheetId).stream().map(HolidayView::of).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public HolidayView add(@PathVariable String sheetId, @Valid @RequestBody HolidayForm form) {
        roles.requireEditor(sheetId, form.user());
        return HolidayView.of(service.add(sheetId, form.user(), form.date()));
    }

    /** The same date added twice at once by two users: the second is refused like any repeat. */
    @ExceptionHandler(DataIntegrityViolationException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public void alreadyAdded() {}
}
