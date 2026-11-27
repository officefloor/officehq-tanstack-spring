package net.officefloor.hq.app.holiday;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/sheets/{sheet}/holidays")
@Validated
public class HolidayController {

    /** A holiday as the screen shows it. */
    public record HolidayView(Long id, String date) {
        static HolidayView of(Holiday h) {
            return new HolidayView(h.getId(), h.getDate().toString());
        }
    }

    /** The add-holiday form: the date (yyyy-mm-dd). */
    public record HolidayForm(@NotBlank @Size(max = 20) String date, @NotBlank @Size(max = 100) String by) {
    }

    private final HolidayService service;

    public HolidayController(HolidayService service) {
        this.service = service;
    }

    @GetMapping
    public List<HolidayView> list(@PathVariable @NotBlank @Size(max = 100) String sheet) {
        return service.list(sheet.trim()).stream().map(HolidayView::of).toList();
    }

    @PostMapping
    public HolidayView add(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @Valid @RequestBody HolidayForm body) {
        LocalDate date;
        try {
            date = LocalDate.parse(body.date().trim());
        } catch (DateTimeParseException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "date must be yyyy-mm-dd");
        }
        return HolidayView.of(service.add(sheet.trim(), date, body.by().trim()));
    }
}
