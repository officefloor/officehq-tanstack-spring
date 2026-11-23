package net.officefloor.hq.app.plan;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.history.AsOf;
import net.officefloor.hq.app.history.HistoryService;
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
            LocalDate start, @Size(max = 100) String every, @Size(max = 100) String day, LocalDate end) {
    }

    public record GenerateRequest(@NotBlank @Size(max = 200) String user) {
    }

    /** A plan as shown: amount with two decimals, every N days or (monthly) the day of the month
     *  (the other null), how many claims it has made so far. */
    public record PlanView(long id, long personId, String amount, LocalDate start, Integer every, Integer day,
            LocalDate end,
            int generated) {
    }

    /** How many claims a generate made. */
    public record GenerateResult(int made) {
    }

    private final PlanService service;
    private final AsOf asOf;
    private final HistoryService history;

    public PlanController(PlanService service, AsOf asOf, HistoryService history) {
        this.service = service;
        this.asOf = asOf;
        this.history = history;
    }

    /** The sheet's plans, in the order they were added. */
    @GetMapping("/plans")
    public List<PlanView> list(@PathVariable String sheetId) {
        String id = sheetId.trim();
        LocalDate day = asOf.date().orElse(null);
        if (day != null) {
            Map<Long, Integer> counts = PlanService.countByPlan(history.listAsOf(id, PlanClaim.class, day));
            return history.listAsOf(id, Plan.class, day).stream()
                    .sorted(java.util.Comparator.comparing(Plan::getId))
                    .map(p -> view(p, counts)).toList();
        }
        Map<Long, Integer> counts = service.generated(id);
        return service.list(id).stream().map(p -> view(p, counts)).toList();
    }

    /** Add a plan to a person; refused (400) for a bad amount, interval or dates. */
    @PostMapping("/people/{personId}/plans")
    public PlanView add(@PathVariable String sheetId, @PathVariable long personId,
            @Valid @RequestBody PlanRequest request) {
        Plan plan = service.add(sheetId.trim(), request.user().trim(), personId, request.amount(), request.start(),
                request.every(), request.day(), request.end());
        return view(plan, Map.of());
    }

    /** Make the DRAFT claims every plan on the sheet is due. */
    @PostMapping("/plans/generate")
    public GenerateResult generate(@PathVariable String sheetId, @Valid @RequestBody GenerateRequest request) {
        return new GenerateResult(service.generate(sheetId.trim(), request.user().trim()));
    }

    private static PlanView view(Plan p, Map<Long, Integer> counts) {
        return new PlanView(p.getId(), p.getPersonId(), p.getAmount().setScale(2).toPlainString(), p.getStart(),
                p.getEveryDays(), p.getDayOfMonth(), p.getEnd(), counts.getOrDefault(p.getId(), 0));
    }
}
