package net.officefloor.hq.app.voidreason;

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
@RequestMapping("/api/sheets/{sheetId}/void-reasons")
public class VoidReasonController {

    public record VoidReasonRequest(@NotBlank @Size(max = 200) String user, @NotNull @Size(max = 200) String reason) {
    }

    public record VoidReasonView(String reason) {
        static VoidReasonView of(VoidReason r) {
            return new VoidReasonView(r.getReason());
        }
    }

    private final VoidReasonService service;
    private final AsOf asOf;
    private final HistoryService history;

    public VoidReasonController(VoidReasonService service, AsOf asOf, HistoryService history) {
        this.service = service;
        this.asOf = asOf;
        this.history = history;
    }

    /** The sheet's void reasons, in the order they were added. */
    @GetMapping
    public List<VoidReasonView> list(@PathVariable String sheetId) {
        LocalDate day = asOf.date().orElse(null);
        if (day != null) {
            return history.listAsOf(sheetId.trim(), VoidReason.class, day).stream()
                    .sorted(Comparator.comparing(VoidReason::getId)).map(VoidReasonView::of).toList();
        }
        return service.list(sheetId.trim()).stream().map(VoidReasonView::of).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public VoidReasonView add(@PathVariable String sheetId, @Valid @RequestBody VoidReasonRequest request) {
        return VoidReasonView.of(service.add(sheetId.trim(), request.user().trim(), request.reason()));
    }

    /** A concurrent add that hit the unique index is refused like any other duplicate. */
    @ExceptionHandler(DataIntegrityViolationException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public void duplicate() {
    }
}
