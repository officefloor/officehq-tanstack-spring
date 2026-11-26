package net.officefloor.hq.app.rate;

import net.officefloor.hq.app.claim.ClaimService;
import net.officefloor.hq.app.role.RoleService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The sheet's rates: list them, and set a grade's rate. */
@RestController
@RequestMapping("/api/sheets/{sheetId}/rates")
public class RateController {

    /**
     * A rate as the form submits it: a percent, 0.00 or more, with at most two decimals (else 400),
     * an optional from-date (none: in force from the beginning of time) and an optional to-date
     * (none: no end; before the from-date: 400).
     */
    public record RateForm(
            @NotNull @DecimalMin("0.00") @Digits(integer = 5, fraction = 2) BigDecimal pct,
            LocalDate from,
            LocalDate to,
            @NotBlank @Size(max = 100) String user) {}

    /**
     * A rate; {@code from} is its from-date, or null when it applies from the beginning of time;
     * {@code to} its to-date, or null when it has no end; {@code level} 0 for the sheet's own, 1 for
     * its parent's, 2 for the parent's parent's, and so on; {@code version} how many versions it has
     * (the one shown, in force, is the newest); {@code forwardAfter} the claim sequence's value when
     * the version in force was saved forward-only (it applies only to claims with a larger
     * {@code addedSeq}), else null; {@code older} its older versions, newest first.
     */
    public record RateView(String grade, LocalDate from, LocalDate to, String pct, int level, int version,
                           Long forwardAfter, List<OlderView> older) {
        static RateView of(Rate r, int level, List<RateVersion> older) {
            return new RateView(r.getGrade(), r.getFrom(), r.getTo(), r.getPct().toPlainString(), level,
                    r.getVersion(), r.getForwardAfter(), older.stream().map(OlderView::of).toList());
        }
    }

    /**
     * An older version of a rate (newest first in {@link RateView#older}): its to-date and percent,
     * and {@code forwardAfter} when it was forward-only.
     */
    public record OlderView(LocalDate to, String pct, Long forwardAfter) {
        static OlderView of(RateVersion v) {
            return new OlderView(v.getTo(), v.getPct().toPlainString(), v.getForwardAfter());
        }
    }

    private final RateService service;

    private final RoleService roles;

    private final net.officefloor.hq.app.sheet.SheetService sheets;

    private final ClaimService claims;

    public RateController(RateService service, RoleService roles, ClaimService claims,
                          net.officefloor.hq.app.sheet.SheetService sheets) {
        this.sheets = sheets;
        this.claims = claims;
        this.roles = roles;
        this.service = service;
    }

    /**
     * The sheet's own rates (level 0), then those of its parent (level 1), the parent's parent
     * (level 2) and so on up to three levels up, each sheet's by grade then from-date.
     */
    @GetMapping
    public List<RateView> list(@PathVariable String sheetId) {
        List<List<Rate>> levels = service.listWithAncestors(sheetId);
        List<RateView> out = new java.util.ArrayList<>();
        for (int level = 0; level < levels.size(); level++) {
            for (Rate r : levels.get(level)) out.add(RateView.of(r, level, service.olderVersions(r)));
        }
        return out;
    }

    @PutMapping("/{grade}")
    public RateView set(@PathVariable String sheetId,
                        @PathVariable String grade,
                        @Valid @RequestBody RateForm form) {
        roles.requireEditor(sheetId, form.user());
        if (!sheets.get(sheetId).hasGrade(grade)) {
            throw new UnknownGradeException(grade);
        }
        Rate rate = service.set(sheetId, form.user(), grade, form.from(), form.to(), form.pct());
        return RateView.of(rate, 0, service.olderVersions(rate));
    }

    /** A rate withdrawal as the button submits it: the rate's from-date (none: the one with none). */
    public record WithdrawForm(LocalDate from, @NotBlank @Size(max = 100) String user) {}

    /** A steward withdraws the newest version of the grade's rate for the from-date. */
    @PostMapping("/{grade}/withdraw")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void withdraw(@PathVariable String sheetId,
                         @PathVariable String grade,
                         @Valid @RequestBody WithdrawForm form) {
        roles.requireEditor(sheetId, form.user());
        service.withdraw(sheetId, form.user(), grade, form.from());
    }

    /** A candidate rate's preview: how many claims would show a different due, and the sum of the differences. */
    public record PreviewView(int count, String diff) {}

    /**
     * Previews a candidate percent (0.00 or more, at most two decimals, else 400) as the grade's
     * rate on every date. Nothing is saved, nothing audited.
     */
    @GetMapping("/{grade}/preview")
    public PreviewView preview(@PathVariable String sheetId, @PathVariable String grade, @RequestParam String pct) {
        if (!sheets.get(sheetId).hasGrade(grade)) {
            throw new UnknownGradeException(grade);
        }
        BigDecimal candidate;
        try {
            candidate = new BigDecimal(pct.strip());
        } catch (NumberFormatException e) {
            throw new BadPreviewException();
        }
        if (candidate.signum() < 0 || candidate.scale() > 2 || candidate.precision() - candidate.scale() > 5) {
            throw new BadPreviewException();
        }
        ClaimService.RatePreview p = claims.previewRate(sheetId, grade, candidate);
        return new PreviewView(p.count(), p.diff().toPlainString());
    }

    @ResponseStatus(HttpStatus.BAD_REQUEST)
    static class BadPreviewException extends RuntimeException {
        BadPreviewException() {
            super("A candidate rate is a percent of 0.00 or more with at most two decimals");
        }
    }

    /** Two users setting a grade's first rate for a from-date at once: the loser is refused. */
    @ExceptionHandler(DataIntegrityViolationException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public void raced() {}

    @ResponseStatus(HttpStatus.BAD_REQUEST)
    static class UnknownGradeException extends RuntimeException {
        UnknownGradeException(String grade) {
            super("No grade " + grade);
        }
    }
}
