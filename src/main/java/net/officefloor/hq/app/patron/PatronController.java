package net.officefloor.hq.app.patron;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import net.officefloor.hq.app.history.AsOf;
import net.officefloor.hq.app.history.HistoryService;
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
@RequestMapping("/api/sheets/{sheetId}")
public class PatronController {

    public record PatronRequest(@NotBlank @Size(max = 200) String user, @NotNull Long patronId) {
    }

    public record PatronView(long personId, long patronId) {
        static PatronView of(Patron p) {
            return new PatronView(p.getPersonId(), p.getPatronId());
        }
    }

    private final PatronService service;
    private final AsOf asOf;
    private final HistoryService history;

    public PatronController(PatronService service, AsOf asOf, HistoryService history) {
        this.service = service;
        this.asOf = asOf;
        this.history = history;
    }

    /** Every patron link on the sheet, in the order they were named. */
    @GetMapping("/patrons")
    public List<PatronView> list(@PathVariable String sheetId) {
        LocalDate day = asOf.date().orElse(null);
        if (day != null) {
            return history.listAsOf(sheetId.trim(), Patron.class, day).stream()
                    .sorted(Comparator.comparing(Patron::getId)).map(PatronView::of).toList();
        }
        return service.list(sheetId.trim()).stream().map(PatronView::of).toList();
    }

    @PostMapping("/people/{personId}/patrons")
    @ResponseStatus(HttpStatus.CREATED)
    public PatronView add(@PathVariable String sheetId, @PathVariable long personId,
            @Valid @RequestBody PatronRequest request) {
        return PatronView.of(service.add(sheetId.trim(), request.user().trim(), personId, request.patronId()));
    }

    /** A concurrent add that hit the unique index is refused like any other duplicate. */
    @ExceptionHandler(DataIntegrityViolationException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public void duplicate() {
    }
}
