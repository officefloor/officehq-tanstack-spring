package net.officefloor.hq.app.plan;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.history.AsOf;
import net.officefloor.hq.app.history.HistoryService;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheetId}")
public class PlanController {

    /** A new plan; amount and every are kept as typed, so the service can refuse a bad one. */
    public record PlanRequest(@NotBlank @Size(max = 200) String user, @Size(max = 100) String amount,
            LocalDate start, @Size(max = 100) String every, @Size(max = 100) String day, LocalDate end,
            @Size(max = 200) String sheet) {
    }

    /** A plan's new amount, kept as typed so the service can refuse a bad one. */
    public record AmountRequest(@NotBlank @Size(max = 200) String user, @Size(max = 100) String amount) {
    }

    public record GenerateRequest(@NotBlank @Size(max = 200) String user) {
    }

    /** A plan as shown: amount with two decimals, every N days or (monthly) the day of the month
     *  (the other null), how many claims it has made so far, and its next dates: the first five plan
     *  dates after the sheet's today and on or before the end, leaving out those a pause skips;
     *  whether it is paused now; and its amount changes, oldest first, as "date amount=amount". */
    public record PlanView(long id, long personId, String amount, LocalDate start, Integer every, Integer day,
            LocalDate end, String sheet,
            int generated, List<LocalDate> nextDates, boolean paused, List<String> changes) {
    }

    /** How many claims a generate made. */
    public record GenerateResult(int made) {
    }

    private final PlanService service;
    private final AsOf asOf;
    private final HistoryService history;
    private final SheetService sheets;

    public PlanController(PlanService service, AsOf asOf, HistoryService history, SheetService sheets) {
        this.sheets = sheets;
        this.service = service;
        this.asOf = asOf;
        this.history = history;
    }

    /** The sheet's plans, in the order they were added. */
    @GetMapping("/plans")
    public List<PlanView> list(@PathVariable String sheetId) {
        String id = sheetId.trim();
        LocalDate day = asOf.date().orElse(null);
        LocalDate today = sheets.today(id);
        if (day != null) {
            Map<Long, Integer> counts = PlanService.countByPlan(history.listAsOf(id, PlanClaim.class, day));
            return history.listAsOf(id, Plan.class, day).stream()
                    .sorted(java.util.Comparator.comparing(Plan::getId))
                    .map(p -> view(p, counts, today)).toList();
        }
        Map<Long, Integer> counts = service.generated(id);
        return service.list(id).stream().map(p -> view(p, counts, today)).toList();
    }

    /** Add a plan to a person; refused (400) for a bad amount, interval or dates, or a sheet that is
     *  not one of this sheet's descendants. */
    @PostMapping("/people/{personId}/plans")
    public PlanView add(@PathVariable String sheetId, @PathVariable long personId,
            @Valid @RequestBody PlanRequest request) {
        Plan plan = service.add(sheetId.trim(), request.user().trim(), personId, request.amount(), request.start(),
                request.every(), request.day(), request.end(), request.sheet());
        return view(plan, Map.of(), sheets.today(sheetId.trim()));
    }

    /** Make the DRAFT claims every plan on the sheet is due. */
    @PostMapping("/plans/generate")
    public GenerateResult generate(@PathVariable String sheetId, @Valid @RequestBody GenerateRequest request) {
        return new GenerateResult(service.generate(sheetId.trim(), request.user().trim()));
    }

    /** Pause a plan on the sheet's today; refused (400) when it is already paused. */
    @PostMapping("/plans/{planId}/pause")
    public PlanView pause(@PathVariable String sheetId, @PathVariable long planId,
            @Valid @RequestBody GenerateRequest request) {
        return paused(sheetId.trim(), request.user().trim(), planId, true);
    }

    /** Resume a paused plan on the sheet's today; refused (400) when it is not paused. */
    @PostMapping("/plans/{planId}/resume")
    public PlanView resume(@PathVariable String sheetId, @PathVariable long planId,
            @Valid @RequestBody GenerateRequest request) {
        return paused(sheetId.trim(), request.user().trim(), planId, false);
    }

    /** Change a plan's amount from the sheet's today; refused (400) for a bad amount. */
    @PostMapping("/plans/{planId}/amount")
    public PlanView amount(@PathVariable String sheetId, @PathVariable long planId,
            @Valid @RequestBody AmountRequest request) {
        Plan plan = service.changeAmount(sheetId.trim(), request.user().trim(), planId, request.amount());
        return view(plan, service.generated(sheetId.trim()), sheets.today(sheetId.trim()));
    }

    private PlanView paused(String sheetId, String user, long planId, boolean paused) {
        Plan plan = service.setPaused(sheetId, user, planId, paused);
        return view(plan, service.generated(sheetId), sheets.today(sheetId));
    }

    private static final int NEXT_DATES = 5;

    private static PlanView view(Plan p, Map<Long, Integer> counts, LocalDate today) {
        return new PlanView(p.getId(), p.getPersonId(), p.getAmount().setScale(2).toPlainString(), p.getStart(),
                p.getEveryDays(), p.getDayOfMonth(), p.getEnd(), p.getTargetSheetId(), counts.getOrDefault(p.getId(), 0),
                p.nextDates(today, NEXT_DATES), p.isPaused(), p.amountChangeLines());
    }
}
