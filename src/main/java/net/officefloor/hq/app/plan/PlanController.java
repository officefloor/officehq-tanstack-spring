package net.officefloor.hq.app.plan;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import net.officefloor.hq.app.role.ViewerGoesThrough;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/sheets/{sheet}")
@Validated
public class PlanController {

    /** A plan as the screen shows it, with how many claims it has made so far and its next plan dates. */
    public record PlanView(Long id, Long personId, String amount, String start, Integer every, Integer day,
            String end, long generated, List<String> nextDates, boolean paused, List<ChangeView> changes,
            String sheet) {
        static PlanView of(Plan p, long generated, List<LocalDate> nextDates, boolean paused,
                List<PlanChange> changes) {
            return new PlanView(p.getId(), p.getPersonId(),
                    p.getAmount().setScale(2, RoundingMode.UNNECESSARY).toPlainString(),
                    p.getStartDate().toString(), p.getEveryDays(), p.getDayOfMonth(), p.getEndDate().toString(), generated,
                    nextDates.stream().map(LocalDate::toString).toList(), paused,
                    changes.stream().map(ChangeView::of).toList(), p.getTargetSheetId());
        }
    }

    /** A change of a plan's amount: the day and the new amount. */
    public record ChangeView(String date, String amount) {
        static ChangeView of(PlanChange c) {
            return new ChangeView(c.getChangedOn().toString(),
                    c.getAmount().setScale(2, RoundingMode.UNNECESSARY).toPlainString());
        }
    }

    /** A new amount for a plan, as the plan form takes one. */
    public record AmountForm(
            @NotNull @Pattern(regexp = "\\s*\\d+(\\.\\d{1,2})?\\s*") String amount,
            @NotBlank @Size(max = 100) String by) {

        BigDecimal amountValue() {
            return new BigDecimal(amount.trim()).setScale(2, RoundingMode.UNNECESSARY);
        }
    }

    /** The plan form: an amount as the claim form takes one (not negative), a start (blank: today), every N days or a day of the month (one of the two), an end. */
    public record PlanForm(
            @NotNull @Pattern(regexp = "\\s*\\d+(\\.\\d{1,2})?\\s*") String amount,
            @Size(max = 20) String start,
            @Pattern(regexp = "\\s*(\\d{1,6})?\\s*") String every,
            @Pattern(regexp = "\\s*(\\d{1,6})?\\s*") String day,
            @NotBlank @Size(max = 20) String end,
            @Size(max = 100) String sheet,
            @NotBlank @Size(max = 100) String by) {

        BigDecimal amountValue() {
            return new BigDecimal(amount.trim()).setScale(2, RoundingMode.UNNECESSARY);
        }

        String sheetValue() {
            return sheet == null || sheet.isBlank() ? null : sheet.trim();
        }

        Integer everyValue() {
            return number(every);
        }

        Integer dayValue() {
            return number(day);
        }

        private static Integer number(String text) {
            return text == null || text.isBlank() ? null : Integer.valueOf(text.trim());
        }

        LocalDate startValue() {
            return start == null || start.isBlank() ? null : date(start);
        }

        LocalDate endValue() {
            return date(end);
        }

        private static LocalDate date(String text) {
            try {
                return LocalDate.parse(text.trim());
            } catch (DateTimeParseException e) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "dates are yyyy-mm-dd");
            }
        }
    }

    /** Who generates. */
    public record GenerateForm(@NotBlank @Size(max = 100) String by) {
    }

    /** Who pauses or resumes a plan. */
    public record PauseForm(@NotBlank @Size(max = 100) String by) {
    }

    /** How many claims a generate made. */
    public record GenerateResult(int made) {
    }

    private final PlanService service;

    public PlanController(PlanService service) {
        this.service = service;
    }

    @GetMapping("/plans")
    public List<PlanView> list(@PathVariable @NotBlank @Size(max = 100) String sheet) {
        return service.list(sheet.trim()).stream().map(p -> PlanView.of(p.plan(), p.generated(), p.nextDates(), p.paused(), p.changes())).toList();
    }

    @PostMapping("/people/{personId}/plans")
    public PlanView add(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long personId,
            @Valid @RequestBody PlanForm body) {
        Plan p = service.add(sheet.trim(), personId, body.amountValue(), body.startValue(), body.everyValue(),
                body.dayValue(), body.endValue(), body.sheetValue(), body.by().trim());
        return PlanView.of(p, 0, List.of(), false, List.of());
    }

    @PostMapping("/plans/{planId}/amount")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void changeAmount(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long planId,
            @Valid @RequestBody AmountForm body) {
        service.changeAmount(sheet.trim(), planId, body.amountValue(), body.by().trim());
    }

    @PostMapping("/plans/{planId}/pause")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void pause(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long planId,
            @Valid @RequestBody PauseForm body) {
        service.pause(sheet.trim(), planId, true, body.by().trim());
    }

    @PostMapping("/plans/{planId}/resume")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void resume(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long planId,
            @Valid @RequestBody PauseForm body) {
        service.pause(sheet.trim(), planId, false, body.by().trim());
    }

    @PostMapping("/plans/generate")
    @ViewerGoesThrough
    public GenerateResult generate(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @Valid @RequestBody GenerateForm body) {
        return new GenerateResult(service.generate(sheet.trim(), body.by().trim()));
    }
}
