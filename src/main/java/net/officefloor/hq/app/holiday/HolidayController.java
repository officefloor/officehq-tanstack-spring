package net.officefloor.hq.app.holiday;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import net.officefloor.hq.app.access.AccessService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheetId}/holidays")
public class HolidayController {

    public record HolidayRequest(@NotNull LocalDate date, @NotBlank @Size(max = 200) String user) {
    }

    public record HolidayView(long id, LocalDate date) {
        static HolidayView of(Holiday h) {
            return new HolidayView(h.getId(), h.getDate());
        }
    }

    private final HolidayService service;
    private final AccessService access;

    public HolidayController(HolidayService service, AccessService access) {
        this.service = service;
        this.access = access;
    }

    /** The sheet's holidays, by date. */
    @GetMapping
    public List<HolidayView> list(@PathVariable String sheetId) {
        return service.list(sheetId).stream().map(HolidayView::of).toList();
    }

    /** Add a holiday to the sheet. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public HolidayView add(@PathVariable String sheetId, @Valid @RequestBody HolidayRequest request) {
        access.requireEditor(sheetId, request.user());
        return HolidayView.of(service.add(sheetId, request.date(), request.user()));
    }
}
