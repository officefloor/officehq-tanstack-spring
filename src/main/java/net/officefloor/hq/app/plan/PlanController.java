package net.officefloor.hq.app.plan;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** People's plans: listing the sheet's plans, adding one for a person, and generating their claims. */
@RestController
@Validated
@RequestMapping("/api/sheets/{sheetId}")
public class PlanController {

    /** A plan as the screen shows it: the amount with two decimals, dates as YYYY-MM-DD, and how
     *  many claims it has made so far, and its next dates: the first five plan dates after the
     *  sheet's today and on or before the end, leaving out those its pauses skip; and whether it is
     *  paused now. */
    public record PlanView(long id, long personId, String amount, LocalDate start, Integer every, Integer day,
            LocalDate end, long generated, List<LocalDate> nextDates, boolean paused, List<ChangeView> changes,
            String sheet) {}

    /** A change of a plan's amount: the day it was made and the new amount with two decimals. */
    public record ChangeView(LocalDate on, String amount) {}

    /** A plan's new amount (as for a claim, not negative). */
    public record AmountRequest(@NotNull @DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal amount) {}

    /** The amount (as for a claim, not negative), the start (blank: the sheet's today), either the
     *  interval in whole days (1 or more) or the day of the month (1 to 31), the end (required), and
     *  optionally a descendant sheet the plan's claims are made on (blank: this sheet). */
    public record PlanRequest(
            @NotNull @DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal amount,
            LocalDate start,
            @Min(1) @Max(100000) Integer every,
            @Min(1) @Max(31) Integer day,
            @NotNull LocalDate end,
            @Size(max = 100) String sheet) {}

    private final PlanService service;

    public PlanController(PlanService service) {
        this.service = service;
    }

    private PlanView view(Plan p, LocalDate today) {
        List<PlanPause> pauses = service.pauses(p.getId());
        return new PlanView(p.getId(), p.getPersonId(), p.getAmount().setScale(2).toPlainString(), p.getStart(),
                p.getEvery(), p.getDay(), p.getEnd(), service.generated(p.getId()),
                p.nextDates(today, PlanService.NEXT_DATES, d -> PlanService.skipped(pauses, d)),
                PlanService.paused(pauses),
                service.changes(p.getId()).stream()
                        .map(c -> new ChangeView(c.getChangedOn(), c.getAmount().setScale(2).toPlainString())).toList(),
                p.getTargetSheet());
    }

    @GetMapping("/plans")
    public List<PlanView> list(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user) {
        PlanService.Listed listed = service.list(sheetId, user.trim());
        return listed.plans().stream().map(p -> view(p, listed.today())).toList();
    }

    @PostMapping("/people/{personId}/plans")
    public PlanView add(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @PathVariable long personId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid PlanRequest body) {
        Plan added = service.add(sheetId, user.trim(), personId, body.amount(), body.start(), body.every(),
                body.day(), body.end(), body.sheet());
        return view(added, service.today(sheetId, user.trim()));
    }

    /** Pauses the plan as of the sheet's today; refused (409) when it is already paused. */
    @PostMapping("/plans/{planId}/pause")
    public PlanView pause(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @PathVariable long planId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user) {
        Plan p = service.pause(sheetId, user.trim(), planId, true);
        return view(p, service.today(sheetId, user.trim()));
    }

    /** Resumes the plan as of the sheet's today; refused (409) when it is not paused. */
    @PostMapping("/plans/{planId}/resume")
    public PlanView resume(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @PathVariable long planId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user) {
        Plan p = service.pause(sheetId, user.trim(), planId, false);
        return view(p, service.today(sheetId, user.trim()));
    }

    /** Changes the plan's amount as of the sheet's today; a bad amount is refused (400). */
    @PostMapping("/plans/{planId}/amount")
    public PlanView changeAmount(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @PathVariable long planId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid AmountRequest body) {
        Plan p = service.changeAmount(sheetId, user.trim(), planId, body.amount());
        return view(p, service.today(sheetId, user.trim()));
    }

    /** Makes the DRAFT claims the sheet's plans call for: how many were made. */
    @PostMapping("/plans/generate")
    @net.officefloor.hq.app.role.ViewerPasses
    public PlanService.Result generate(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user) {
        return service.generate(sheetId, user.trim());
    }
}
