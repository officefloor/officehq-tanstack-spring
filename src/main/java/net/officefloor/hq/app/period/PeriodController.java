package net.officefloor.hq.app.period;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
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

@RestController
@RequestMapping("/api/sheets/{sheetId}/periods")
public class PeriodController {

    /** A period as entered; a missing from-date is the sheet's today. The name has no spaces
     *  inside it, as it appears in audit records and test ids. */
    public record PeriodRequest(
            @NotBlank @Size(max = 200) String user,
            @NotBlank @Size(max = 200) @Pattern(regexp = "\\s*\\S+\\s*") String name,
            LocalDate from,
            @NotNull LocalDate to) {
    }

    public record PeriodView(long id, String name, LocalDate from, LocalDate to) {
        static PeriodView of(Period p) {
            return new PeriodView(p.getId(), p.getName(), p.getFromDate(), p.getToDate());
        }
    }

    private final PeriodService service;

    public PeriodController(PeriodService service) {
        this.service = service;
    }

    /** The sheet's periods, earliest first. */
    @GetMapping
    public List<PeriodView> list(@PathVariable String sheetId) {
        return service.list(sheetId.trim()).stream().map(PeriodView::of).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PeriodView add(@PathVariable String sheetId, @Valid @RequestBody PeriodRequest request) {
        return PeriodView.of(service.add(sheetId.trim(), request.user().trim(), request.name(),
                request.from(), request.to()));
    }

    /** A concurrent add that hit the unique-name index is refused like any other duplicate. */
    @ExceptionHandler(DataIntegrityViolationException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public void duplicate() {
    }
}
