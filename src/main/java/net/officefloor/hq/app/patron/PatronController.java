package net.officefloor.hq.app.patron;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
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

    /** A patron link with the patron's share of 100.00 (see {@link PatronShares}). */
    public record PatronView(long personId, long patronId, String share) {
        static PatronView of(Patron p, Map<Long, BigDecimal> shares) {
            BigDecimal share = shares.get(p.getId());
            return new PatronView(p.getPersonId(), p.getPatronId(), share == null ? null : share.toPlainString());
        }
    }

    private static List<PatronView> views(List<Patron> links) {
        Map<Long, BigDecimal> shares = PatronShares.of(links);
        return links.stream().map(p -> PatronView.of(p, shares)).toList();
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
            return views(history.listAsOf(sheetId.trim(), Patron.class, day).stream()
                    .sorted(Comparator.comparing(Patron::getId)).toList());
        }
        return views(service.list(sheetId.trim()));
    }

    @PostMapping("/people/{personId}/patrons")
    @ResponseStatus(HttpStatus.CREATED)
    public PatronView add(@PathVariable String sheetId, @PathVariable long personId,
            @Valid @RequestBody PatronRequest request) {
        String sheet = sheetId.trim();
        Patron saved = service.add(sheet, request.user().trim(), personId, request.patronId());
        return PatronView.of(saved, PatronShares.of(service.list(sheet)));
    }

    /** A concurrent add that hit the unique index is refused like any other duplicate. */
    @ExceptionHandler(DataIntegrityViolationException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public void duplicate() {
    }
}
