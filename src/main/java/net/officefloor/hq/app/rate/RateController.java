package net.officefloor.hq.app.rate;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Comparator;
import net.officefloor.hq.app.history.AsOf;
import net.officefloor.hq.app.history.HistoryService;
import java.util.List;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import net.officefloor.hq.app.claim.ClaimService;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheetId}/rates")
public class RateController {

    /** A rate as entered: a grade, an optional from-date, an optional to-date (not before the from-date) and a percent of 0.00 or more with up to two decimals. */
    public record RateRequest(
            @NotBlank @Size(max = 200) String user,
            @NotNull @Pattern(regexp = "[A-Z]{1,3}") String grade,
            LocalDate from,
            LocalDate to,
            @NotNull @DecimalMin("0.00") @Digits(integer = 5, fraction = 2) BigDecimal rate) {
    }

    /** A rate as the screen sees it; {@code version} its version count; {@code rate} is a string with exactly two decimals, {@code from} null from the start, {@code to} null with no end.
     *  {@code after} is set when the rate is forward-only: it applies only to claims whose {@code added} stamp is
     *  after it; {@code older} its older versions, newest first, for the claims it does not apply to. */
    public record RateView(String grade, LocalDate from, LocalDate to, String rate, int version, Long after,
            List<OlderView> older) {
        static RateView of(Rate r) {
            return new RateView(r.getGrade(), r.getFromDate(), r.getToDate(),
                    r.getRate().setScale(2, RoundingMode.UNNECESSARY).toPlainString(),
                    Math.max(1, r.getVersion()), r.getForwardAfter(),
                    r.getOlder().stream().map(OlderView::of).toList());
        }
    }

    /** An older version of a rate: its value, to-date and forward-only stamp (null: it applied to every claim). */
    public record OlderView(LocalDate to, String rate, Long after) {
        static OlderView of(RateVersion v) {
            return new OlderView(v.getToDate(), v.getRate().setScale(2, RoundingMode.UNNECESSARY).toPlainString(),
                    v.getForwardAfter());
        }
    }

    private final RateService service;
    private final AsOf asOf;
    private final HistoryService history;
    private final ClaimService claims;
    private final RateChain chain;

    public RateController(RateService service, AsOf asOf, HistoryService history, ClaimService claims, RateChain chain) {
        this.chain = chain;
        this.claims = claims;
        this.service = service;
        this.asOf = asOf;
        this.history = history;
    }

    /** The sheet's rates, by grade then from-date (from the start first). */
    @GetMapping
    public List<RateView> list(@PathVariable String sheetId) {
        LocalDate day = asOf.date().orElse(null);
        if (day != null) {
            return history.listAsOf(sheetId.trim(), Rate.class, day).stream()
                    .sorted(Comparator.comparing(Rate::getGrade).thenComparing(RateService.BY_FROM))
                    .map(RateView::of).toList();
        }
        return service.list(sheetId.trim()).stream().map(RateView::of).toList();
    }

    /** The rates of the sheet's ancestors, nearest first (up to three levels up), each by grade then
     *  from-date: where the sheet has no rate in force for a grade on a date, the nearest one's applies. */
    @GetMapping("/ancestors")
    public List<List<RateView>> ancestors(@PathVariable String sheetId) {
        String id = sheetId.trim();
        LocalDate day = asOf.date().orElse(null);
        if (day != null) {
            // The parent is not dated: the sheets above are as they are linked now, each one's rates as of the day.
            return chain.ancestors(id).stream()
                    .map(a -> history.listAsOf(a, Rate.class, day).stream()
                            .sorted(Comparator.comparing(Rate::getGrade).thenComparing(RateService.BY_FROM))
                            .map(RateView::of).toList())
                    .toList();
        }
        List<List<Rate>> all = chain.of(id);
        return all.subList(1, all.size()).stream()
                .map(level -> level.stream()
                        .sorted(Comparator.comparing(Rate::getGrade).thenComparing(RateService.BY_FROM))
                        .map(RateView::of).toList())
                .toList();
    }

    @PostMapping
    public RateView set(@PathVariable String sheetId, @Valid @RequestBody RateRequest request) {
        return RateView.of(service.set(sheetId.trim(), request.user().trim(), request.grade(), request.from(), request.to(), request.rate()));
    }

    /** Who withdraws a rate's newest version. */
    public record WithdrawRequest(@NotBlank @Size(max = 200) String user) {
    }

    /** Withdraw the newest version of a grade's rate from a from-date ({@code start}: from the start);
     *  the version before it applies again, or with none the rate is gone. Stewards only (403). */
    @PostMapping("/{grade}/{from}/withdraw")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void withdraw(@PathVariable String sheetId, @PathVariable String grade, @PathVariable String from,
            @Valid @RequestBody WithdrawRequest request) {
        LocalDate day;
        try {
            day = "start".equals(from) ? null : LocalDate.parse(from);
        } catch (java.time.format.DateTimeParseException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Not a date");
        }
        service.withdraw(sheetId.trim(), request.user().trim(), grade, day);
    }

    /** A rate preview as the screen sees it: the count of claims whose due would differ, and the
     *  sum of the differences with two decimals (negative when lower). */
    public record PreviewView(int count, String diff) {
    }

    /** Preview a candidate rate for a grade on every date; nothing is saved or audited. */
    @GetMapping("/preview")
    public PreviewView preview(@PathVariable String sheetId, @RequestParam String user,
            @RequestParam String grade, @RequestParam String rate) {
        if (!grade.matches("[A-Z]{1,3}") || !rate.trim().matches("\\d{1,5}(\\.\\d{1,2})?")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Enter a grade and a percent of 0.00 or more");
        }
        ClaimService.RatePreview p = claims.previewRate(sheetId.trim(), user.trim(), grade, new BigDecimal(rate.trim()));
        return new PreviewView(p.count(), p.diff().toPlainString());
    }

    /** Two users setting a new rate for the same grade and from-date at once: the loser is refused. */
    @ExceptionHandler(DataIntegrityViolationException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public void conflict() {
    }
}
