package net.officefloor.hq.app.holiday;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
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
@RequestMapping("/api/sheets/{sheet}/holidays")
@Validated
public class HolidayController {

    /** Who adds the holiday, and its date. */
    public record HolidayRequest(@NotBlank @Size(max = 100) String user, @NotNull LocalDate date) {
    }

    private final HolidayService service;

    public HolidayController(HolidayService service) {
        this.service = service;
    }

    /** The sheet's holidays, earliest first. */
    @GetMapping
    public List<String> list(@PathVariable @NotBlank @Size(max = 100) String sheet) {
        return days(service.list(sheet));
    }

    /** Adds a date to the sheet's holidays; the list as it now stands is returned. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public List<String> add(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @RequestBody @Valid HolidayRequest request) {
        service.add(sheet, request.user(), request.date());
        return days(service.list(sheet));
    }

    private static List<String> days(List<LocalDate> days) {
        return days.stream().map(LocalDate::toString).toList();
    }
}
