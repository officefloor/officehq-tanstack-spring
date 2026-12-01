package net.officefloor.hq.app.plan;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheetId}")
public class PlanController {

    /** A plan to add, by the signed-in user; bad values are refused by the service. */
    public record PlanRequest(@NotBlank @Size(max = 200) String user, @Size(max = 40) String amount,
            @Size(max = 40) String start, @Size(max = 40) String every, @Size(max = 40) String end,
            @Size(max = 40) String day, @Size(max = 200) String sheet) {
    }

    /** A plan: its person, amount with two decimals, dates, interval and how many claims it has made. */
    public record PlanView(Long id, Long personId, String amount, String start, Integer every, String end,
            int generated, Integer day, List<String> nextDates, boolean paused, List<ChangeView> changes,
            String sheet) {
        static PlanView of(PlanService.PlanCount c) {
            Plan p = c.plan();
            return new PlanView(p.getId(), p.getPersonId(), p.getAmount().setScale(2).toPlainString(),
                    p.getStart().toString(), p.getEvery(), p.getEnd().toString(), c.generated(),
                    p.getDay(), c.nextDates().stream().map(Object::toString).toList(), c.paused(),
                    c.changes().stream().map(ChangeView::of).toList(), p.getTargetSheetId());
        }
    }

    /** One change of a plan's amount: the day it was made and the new amount with two decimals. */
    public record ChangeView(String on, String amount) {
        static ChangeView of(PlanChange c) {
            return new ChangeView(c.getChangedOn().toString(), c.getAmount().setScale(2).toPlainString());
        }
    }

    /** A change of a plan's amount, by the signed-in user; a bad amount is refused by the service. */
    public record AmountRequest(@NotBlank @Size(max = 200) String user, @Size(max = 40) String amount) {
    }

    /** A generate request, by the signed-in user. */
    public record GenerateRequest(@NotBlank @Size(max = 200) String user) {
    }

    /** How many claims the generate made. */
    public record GenerateResult(int made) {
    }

    private final PlanService service;

    public PlanController(PlanService service) {
        this.service = service;
    }

    @GetMapping("/plans")
    public List<PlanView> list(@PathVariable String sheetId) {
        return service.list(sheetId.trim()).stream().map(PlanView::of).toList();
    }

    @PostMapping("/people/{personId}/plans")
    @ResponseStatus(HttpStatus.CREATED)
    public PlanView add(@PathVariable String sheetId, @PathVariable Long personId,
            @Valid @RequestBody PlanRequest request) {
        Plan plan = service.add(sheetId.trim(), request.user(), personId, request.amount(), request.start(),
                request.every(), request.day(), request.end(), request.sheet());
        return PlanView.of(new PlanService.PlanCount(plan, 0,
                service.nextDates(sheetId.trim(), plan), false, List.of()));
    }

    /** A pause or resume request, by the signed-in user. */
    public record PauseRequest(@NotBlank @Size(max = 200) String user) {
    }

    @PostMapping("/plans/{planId}/pause")
    public PlanView pause(@PathVariable String sheetId, @PathVariable Long planId,
            @Valid @RequestBody PauseRequest request) {
        return PlanView.of(service.pause(sheetId.trim(), request.user(), planId, true));
    }

    @PostMapping("/plans/{planId}/resume")
    public PlanView resume(@PathVariable String sheetId, @PathVariable Long planId,
            @Valid @RequestBody PauseRequest request) {
        return PlanView.of(service.pause(sheetId.trim(), request.user(), planId, false));
    }

    @PostMapping("/plans/{planId}/amount")
    public PlanView changeAmount(@PathVariable String sheetId, @PathVariable Long planId,
            @Valid @RequestBody AmountRequest request) {
        return PlanView.of(service.changeAmount(sheetId.trim(), request.user(), planId, request.amount()));
    }

    @PostMapping("/plans/generate")
    public GenerateResult generate(@PathVariable String sheetId, @Valid @RequestBody GenerateRequest request) {
        return new GenerateResult(service.generate(sheetId.trim(), request.user()));
    }
}
