package net.officefloor.hq.app.plan;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import net.officefloor.hq.app.access.ViewerPasses;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheet}")
@Validated
public class PlanController {

    /** A plan as entered: an amount (two decimals at most), a start, either every N days or a day of
     *  the month, and an end. */
    public record PlanRequest(@NotBlank @Size(max = 100) String user,
            @NotNull @Digits(integer = 12, fraction = 2) BigDecimal amount, @NotNull LocalDate start,
            Integer every, Integer day, @NotNull LocalDate end, @Size(max = 100) String sheet) {
    }

    /** Who generates the plans' claims, or pauses or resumes a plan. */
    public record GenerateRequest(@NotBlank @Size(max = 100) String user) {
    }

    /** A plan's new amount (two decimals at most). */
    public record AmountRequest(@NotBlank @Size(max = 100) String user,
            @NotNull @Digits(integer = 12, fraction = 2) BigDecimal amount) {
    }

    /** A plan as shown, with how many claims it has made so far and its next dates after the sheet's today. */
    public record PlanView(Long id, Long personId, String amount, LocalDate start, Integer every, Integer day,
            LocalDate end, long generated, String nextDates, boolean paused, List<String> changes, String sheet) {
        static PlanView of(PlanService.PlanCount c) {
            Plan p = c.plan();
            return new PlanView(p.getId(), p.getPersonId(), p.getAmount().setScale(2).toPlainString(), p.getStart(),
                    p.getEvery(), p.getDay(), p.getEnd(), c.generated(),
                    String.join(", ", c.nextDates().stream().map(LocalDate::toString).toList()), c.paused(), c.changes(),
                    p.getTargetSheetId());
        }
    }

    /** How many claims a generate made. */
    public record GenerateView(int made) {
    }

    private final PlanService service;

    public PlanController(PlanService service) {
        this.service = service;
    }

    /** The sheet's plans, in the order added. */
    @GetMapping("/plans")
    public List<PlanView> list(@PathVariable @NotBlank @Size(max = 100) String sheet) {
        return service.list(sheet).stream().map(PlanView::of).toList();
    }

    /** Adds a plan to the person. */
    @PostMapping("/people/{personId}/plans")
    @ResponseStatus(HttpStatus.CREATED)
    public PlanView add(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long personId,
            @RequestBody @Valid PlanRequest request) {
        Plan p = service.add(sheet, request.user(), personId, request.amount(), request.start(), request.every(),
                request.day(), request.end(), request.sheet());
        return PlanView.of(new PlanService.PlanCount(p, 0, service.nextDates(sheet, p), false, List.of()));
    }

    /** Pauses the plan from the sheet's today; refused when it is paused already. */
    @PostMapping("/plans/{planId}/pause")
    public PlanView pause(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long planId,
            @RequestBody @Valid GenerateRequest request) {
        return PlanView.of(service.view(sheet, service.pause(sheet, request.user(), planId)));
    }

    /** Resumes the plan from the sheet's today; refused when it is not paused. */
    @PostMapping("/plans/{planId}/resume")
    public PlanView resume(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long planId,
            @RequestBody @Valid GenerateRequest request) {
        return PlanView.of(service.view(sheet, service.resume(sheet, request.user(), planId)));
    }

    /** Changes the plan's amount for the claims generated from now on. */
    @PostMapping("/plans/{planId}/amount")
    public PlanView changeAmount(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long planId,
            @RequestBody @Valid AmountRequest request) {
        service.changeAmount(sheet, request.user(), planId, request.amount());
        service.reachDrafts(sheet, request.user(), planId);
        return PlanView.of(service.view(sheet, service.require(sheet, planId)));
    }

    /** Makes the plans' DRAFT claims that are due and not made yet. */
    @ViewerPasses
    @PostMapping("/plans/generate")
    public GenerateView generate(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @RequestBody @Valid GenerateRequest request) {
        return new GenerateView(service.generate(sheet, request.user()));
    }
}
