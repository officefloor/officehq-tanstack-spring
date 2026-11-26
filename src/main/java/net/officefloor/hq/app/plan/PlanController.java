package net.officefloor.hq.app.plan;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import net.officefloor.hq.app.role.RoleService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The plans on a sheet: list them, add one to a person, and generate their claims. */
@RestController
@RequestMapping("/api/sheets/{sheetId}")
public class PlanController {

    /**
     * A new plan: an amount (0.00 or more, two decimals at most), a start, either every N days (1 or
     * more) or a day of the month (1 to 31), an end.
     */
    public record PlanForm(
            @NotNull @DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal amount,
            @NotNull LocalDate start,
            @Min(1) Integer every,
            @Min(1) @Max(31) Integer day,
            @NotNull LocalDate end,
            @Size(max = 255) String sheet,
            @NotBlank @Size(max = 100) String user) {}

    /** A plan's new amount: 0.00 or more, two decimals at most. */
    public record AmountForm(
            @NotNull @DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal amount,
            @NotBlank @Size(max = 100) String user) {}

    /** One change of a plan's amount: the day it was made and the new amount. */
    public record ChangeView(LocalDate date, BigDecimal amount) {}

    public record UserForm(@NotBlank @Size(max = 100) String user) {}

    public record PlanView(Long id, Long personId, BigDecimal amount, LocalDate start, Integer every, Integer day,
                           LocalDate end, String sheet,
                           long generated, String nextDates, boolean paused, List<ChangeView> changes) {
        static PlanView of(PlanService.PlanWithCount p) {
            Plan plan = p.plan();
            return new PlanView(plan.getId(), plan.getPersonId(), plan.getAmount(), plan.getStart(),
                    plan.getEveryDays(), plan.getDayOfMonth(), plan.getEnd(), plan.getTargetSheetId(), p.generated(),
                    p.nextDates().stream().map(LocalDate::toString).collect(java.util.stream.Collectors.joining(", ")),
                    p.paused(),
                    p.changes().stream().map(c -> new ChangeView(c.getChangedOn(), c.getAmount())).toList());
        }
    }

    /** How many claims a generate made. */
    public record GenerateResult(int generated) {}

    private final PlanService service;
    private final RoleService roles;

    public PlanController(PlanService service, RoleService roles) {
        this.service = service;
        this.roles = roles;
    }

    @GetMapping("/plans")
    public List<PlanView> list(@PathVariable String sheetId) {
        return service.list(sheetId).stream().map(PlanView::of).toList();
    }

    @PostMapping("/people/{personId}/plans")
    @ResponseStatus(HttpStatus.CREATED)
    public PlanView add(@PathVariable String sheetId, @PathVariable Long personId, @Valid @RequestBody PlanForm form) {
        roles.requireEditor(sheetId, form.user());
        return PlanView.of(service.add(sheetId, form.user(), personId, form.amount(), form.start(), form.every(),
                form.day(), form.end(), form.sheet()));
    }

    @PostMapping("/plans/{planId}/pause")
    public PlanView pause(@PathVariable String sheetId, @PathVariable Long planId, @Valid @RequestBody UserForm form) {
        roles.requireEditor(sheetId, form.user());
        return PlanView.of(service.pause(sheetId, form.user(), planId, true));
    }

    @PostMapping("/plans/{planId}/resume")
    public PlanView resume(@PathVariable String sheetId, @PathVariable Long planId, @Valid @RequestBody UserForm form) {
        roles.requireEditor(sheetId, form.user());
        return PlanView.of(service.pause(sheetId, form.user(), planId, false));
    }

    @PostMapping("/plans/{planId}/amount")
    public PlanView changeAmount(@PathVariable String sheetId, @PathVariable Long planId,
                                 @Valid @RequestBody AmountForm form) {
        roles.requireEditor(sheetId, form.user());
        return PlanView.of(service.changeAmount(sheetId, form.user(), planId, form.amount()));
    }

    @PostMapping("/plans/generate")
    public GenerateResult generate(@PathVariable String sheetId, @Valid @RequestBody UserForm form) {
        // Nothing due to make: there is nothing to refuse, so anyone is told none were made.
        if (!service.hasPending(sheetId)) {
            return new GenerateResult(0);
        }
        // A viewer may add no claim: every date is refused for them, so they are told none were made.
        if (roles.isViewer(sheetId, form.user())) {
            return new GenerateResult(0);
        }
        roles.requireEditor(sheetId, form.user());
        return new GenerateResult(service.generate(sheetId, form.user()));
    }
}
