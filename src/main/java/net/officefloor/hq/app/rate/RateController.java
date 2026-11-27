package net.officefloor.hq.app.rate;

import net.officefloor.hq.app.access.AccessService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.http.HttpStatus;

@RestController
@RequestMapping("/api/sheets/{sheetId}/rates")
public class RateController {

    /**
     * A rate as the form sends it: a percent, 0.00 or more, with at most two decimals, and the date
     * it applies from (missing: from the beginning of time) and through (missing: open-ended).
     */
    public record RateRequest(
            @NotNull @Pattern(regexp = "\\s*\\d{1,5}(\\.\\d{1,2})?\\s*") String pct,
            LocalDate from,
            LocalDate to,
            @NotBlank @Size(max = 200) String user) {

        BigDecimal pctValue() {
            return new BigDecimal(pct.strip()).setScale(2);
        }
    }

    /**
     * A grade's rate as the screen shows it; the percent always carries two decimals, and from is
     * null when the rate applies from the beginning of time; to is null when it has no to-date. Level 0
     * is the sheet's own rate; 1 its parent sheet's, 2 the parent's parent's, 3 the next one up; higher levels
     * are, for a cloned sheet, the sheet it was cloned from, its parents and its source, and so on. Version is
     * how many versions the rate has (it shows its newest). ForwardAfter is the stamp of a forward-only
     * rate (null: it applies to every claim): it applies only to claims whose addedSeq is greater; older
     * lists the rate's older versions, newest first, which a claim added before a forward-only version keeps.
     */
    public record RateView(String grade, LocalDate from, LocalDate to, String pct, int level, int version,
            Long forwardAfter, List<OlderView> older) {
    }

    /** An older version of a rate: its percent, to-date and forward-only stamp. */
    public record OlderView(String pct, LocalDate to, Long forwardAfter) {
    }

    private RateView view(Rate r, int level) {
        return new RateView(r.getGrade(), r.getFromDate(), r.getToDate(), r.getPct().setScale(2).toPlainString(), level,
                r.getVersion(), r.getForwardAfter(),
                versions.findByRateIdOrderByVersionDesc(r.getId()).stream()
                        .map(v -> new OlderView(v.getPct().setScale(2).toPlainString(), v.getToDate(), v.getForwardAfter()))
                        .toList());
    }

    private final RateService service;
    private final AccessService access;
    private final RateVersionRepository versions;

    public RateController(RateService service, AccessService access, RateVersionRepository versions) {
        this.versions = versions;
        this.service = service;
        this.access = access;
    }

    /**
     * The sheet's rates, by grade then from-date; a grade without one is left out. Then the rates of its
     * ancestors (up to three levels up), which a grade with no rate in force on a date falls back on.
     */
    @GetMapping
    public List<RateView> list(@PathVariable String sheetId) {
        return service.listWithAncestors(sheetId).stream().map(l -> view(l.rate(), l.level())).toList();
    }

    /** Set a grade's rate from a from-date, as a new version of the one it had from that date. */
    @PutMapping("/{grade:[A-Z]{1,3}}")
    public RateView set(@PathVariable String sheetId, @PathVariable String grade,
            @Valid @RequestBody RateRequest request) {
        access.requireEditor(sheetId, request.user());
        return view(service.set(sheetId, grade, request.from(), request.to(), request.pctValue(), request.user()), 0);
    }

    /** Which rate to withdraw: its from-date (missing: the one from the beginning of time), and who withdraws it. */
    public record WithdrawRequest(LocalDate from, @NotBlank @Size(max = 200) String user) {
    }

    /** Withdraw the newest version of a grade's rate from a from-date; only a steward may. */
    @PostMapping("/{grade:[A-Z]{1,3}}/withdraw")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void withdraw(@PathVariable String sheetId, @PathVariable String grade,
            @Valid @RequestBody WithdrawRequest request) {
        access.requireSteward(sheetId, request.user(), "Only a steward can withdraw a rate");
        service.withdraw(sheetId, grade, request.from(), request.user());
    }
}
