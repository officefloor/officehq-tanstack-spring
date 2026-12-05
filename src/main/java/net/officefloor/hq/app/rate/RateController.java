package net.officefloor.hq.app.rate;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The rates on a sheet: per grade, one per from-date. The signed-in name travels in the X-User header. */
@RestController
@RequestMapping("/api/sheets/{sheetId}/rates")
@Validated
public class RateController {

    /**
     * A rate as the screen shows it; the percent always carries two decimals, and {@code from}
     * (yyyy-MM-dd) is null for a rate that applies from the beginning of time, {@code to} null for one
     * with no end. {@code level} is 0 for the sheet's own rate, 1 for its parent's, 2 for the parent's
     * parent's, and so on. {@code version} is the number of the newest version (the one shown, in
     * force): how many versions the rate has. {@code after} is, for a forward-only rate, the highest
     * claim id when it was saved: it prices only claims added after that ({@code seq} of a claim);
     * null when it prices every claim. {@code older} are its older versions, oldest first, that a
     * claim falls back to when the newest does not apply to it.
     */
    public record RateView(String grade, String from, String pct, String to, int level, int version, Long after,
            List<OlderView> older) {
        static RateView of(Rate r) {
            return new RateView(r.getGrade(), r.getFrom() == null ? null : r.getFrom().toString(),
                    r.getPct().toPlainString(), r.getTo() == null ? null : r.getTo().toString(), r.getLevel(),
                    r.getVersion(), r.getAfterClaim(), r.getOlder().stream().map(OlderView::of).toList());
        }
    }

    /** An older version of a rate: its number, percent, to-date and (forward-only) claim id it follows. */
    public record OlderView(int version, String pct, String to, Long after) {
        static OlderView of(RateVersion v) {
            return new OlderView(v.getVersion(), v.getPct().toPlainString(),
                    v.getTo() == null ? null : v.getTo().toString(), v.getAfterClaim());
        }
    }

    /**
     * A rate as the form submits it: a percent, 0.00 or more, with up to two decimals, and an
     * optional date it applies from and an optional date it applies through.
     */
    public record RateRequest(@NotNull @DecimalMin("0.00") @Digits(integer = 5, fraction = 2) BigDecimal pct,
            LocalDate from, LocalDate to) {
    }

    private final RateService service;

    public RateController(RateService service) {
        this.service = service;
    }

    @GetMapping
    public List<RateView> list(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @RequestHeader(name = "X-User", defaultValue = "") String user) {
        return service.list(sheetId, userOf(user)).stream().map(RateView::of).toList();
    }

    @PutMapping("/{grade}")
    public RateView set(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @PathVariable @Pattern(regexp = "[A-Z]{1,3}") String grade,
            @RequestHeader(name = "X-User", defaultValue = "") String user,
            @RequestBody @Valid RateRequest request) {
        return RateView.of(service.set(sheetId, userOf(user), grade, request.from(), request.to(), request.pct()));
    }

    /** A steward withdraws the newest version of the grade's rate from a date (absent: from the beginning of time). */
    @DeleteMapping("/{grade}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void withdraw(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @PathVariable @Pattern(regexp = "[A-Z]{1,3}") String grade,
            @RequestHeader(name = "X-User", defaultValue = "") String user,
            @RequestParam(required = false) LocalDate from) {
        service.withdraw(sheetId, userOf(user), grade, from);
    }

    /** Pasted rate lines: grade,rate,from,to (the last two may be absent or blank), one per line. */
    public record ImportRequest(@NotNull @Size(max = 100_000) String text) {
    }

    /** How many rates an import set. */
    public record ImportResult(int set) {
    }

    @PostMapping("/import")
    public ImportResult importRates(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @RequestHeader(name = "X-User", defaultValue = "") String user,
            @RequestBody @Valid ImportRequest request) {
        return new ImportResult(service.importRates(sheetId, userOf(user), request.text()));
    }

    private static String userOf(String user) {
        return user.isBlank() ? "?" : user.trim();
    }
}
