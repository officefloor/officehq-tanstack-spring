package net.officefloor.hq.app.plan;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import net.officefloor.hq.app.settings.ViewerCounts;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The plans on a sheet. The signed-in name travels in the X-User header. */
@RestController
@RequestMapping("/api/sheets/{sheetId}")
@Validated
public class PlanController {

    /** A plan as the screen shows it; the amount always carries two decimals; generated is how many claims it has made. */
    public record PlanView(long id, long personId, String amount, LocalDate start, Integer every, Integer day,
            LocalDate end, String sheet, long generated, String nextDates, boolean paused, List<ChangeView> changes) {
        static PlanView of(PlanService.PlanWithCount p) {
            Plan plan = p.plan();
            return new PlanView(plan.getId(), plan.getPersonId(), plan.getAmount().toPlainString(), plan.getStart(),
                    plan.getEvery(), plan.getDay(), plan.getEnd(), plan.getTargetSheetId(), p.generated(),
                    String.join(", ", p.nextDates().stream().map(LocalDate::toString).toList()), p.paused(),
                    p.changes().stream().map(c -> new ChangeView(c.getChangedOn(), c.getAmount().toPlainString()))
                            .toList());
        }
    }

    /** A change of a plan's amount: the sheet's today it was made on, and the new amount (two decimals). */
    public record ChangeView(LocalDate date, String amount) {
    }

    /** A plan's new amount. */
    public record AmountRequest(@NotNull BigDecimal amount) {
    }

    /**
     * A plan as the person's row submits it (a missing start is the sheet's today): either every N
     * days or monthly on a day of the month.
     */
    public record PlanRequest(@NotNull BigDecimal amount, LocalDate start, Integer every, Integer day,
            @NotNull LocalDate end, @Size(max = 100) String sheet) {
    }

    /** How a generate went: how many claims it made. */
    public record GenerateView(int made) {
    }

    private final PlanService service;

    public PlanController(PlanService service) {
        this.service = service;
    }

    @GetMapping("/plans")
    public List<PlanView> list(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @RequestHeader(name = "X-User", defaultValue = "") String user) {
        return service.list(sheetId, userOf(user)).stream().map(PlanView::of).toList();
    }

    @PostMapping("/people/{personId}/plans")
    public PlanView add(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @PathVariable long personId,
            @RequestHeader(name = "X-User", defaultValue = "") String user,
            @RequestBody @Valid PlanRequest request) {
        PlanService.PlanWithCount plan = service.add(sheetId, userOf(user), personId, request.amount(), request.start(), request.every(),
                request.day(), request.end(), request.sheet());
        return PlanView.of(plan);
    }

    /** Pause a plan as of the sheet's today; refused (409) when it is already paused. */
    @PostMapping("/plans/{planId}/pause")
    public PlanView pause(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @PathVariable long planId,
            @RequestHeader(name = "X-User", defaultValue = "") String user) {
        return PlanView.of(service.pause(sheetId, userOf(user), planId, true));
    }

    /** Resume a paused plan as of the sheet's today; refused (409) when it is not paused. */
    @PostMapping("/plans/{planId}/resume")
    public PlanView resume(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @PathVariable long planId,
            @RequestHeader(name = "X-User", defaultValue = "") String user) {
        return PlanView.of(service.pause(sheetId, userOf(user), planId, false));
    }

    /** Change a plan's amount for the claims generated from now on; refused (422) for a bad amount. */
    @PostMapping("/plans/{planId}/amount")
    public PlanView changeAmount(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @PathVariable long planId,
            @RequestHeader(name = "X-User", defaultValue = "") String user,
            @RequestBody @Valid AmountRequest request) {
        return PlanView.of(service.changeAmount(sheetId, userOf(user), planId, request.amount()));
    }

    /** Make the plans' DRAFT claims due by the sheet's today. */
    @ViewerCounts
    @PostMapping("/plans/generate")
    public GenerateView generate(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @RequestHeader(name = "X-User", defaultValue = "") String user) {
        return new GenerateView(service.generate(sheetId, userOf(user)));
    }

    private static String userOf(String user) {
        return user.isBlank() ? "?" : user.trim();
    }
}
