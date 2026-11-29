package net.officefloor.hq.app.plans;

import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import net.officefloor.hq.app.session.CurrentUser;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** People's plans: added from a person's row, and generated into DRAFT claims from one button on the screen. */
@RestController
@RequestMapping("/api/sheets/{sheet}")
public class PlanController {

    /** A plan as the screen shows it: the amount with two decimals, dates as YYYY-MM-DD, and how many claims it has
     *  made so far and its next dates after the sheet's today. */
    public record PlanView(long id, long personId, String amount, String start, Integer every, Integer day, String end,
                           int generated, List<String> nextDates, boolean paused, List<ChangeView> changes,
                           String sheet) {
        static PlanView of(Plan p, int generated, List<LocalDate> nextDates, boolean paused) {
            return of(p, generated, nextDates, paused, List.of());
        }

        static PlanView of(Plan p, int generated, List<LocalDate> nextDates, boolean paused, List<PlanChange> changes) {
            return new PlanView(p.getId(), p.getPersonId(), p.getAmount().setScale(2, RoundingMode.UNNECESSARY).toPlainString(),
                    p.getStartDate().toString(), p.getEveryDays(), p.getDayOfMonth(), p.getEndDate().toString(), generated,
                    nextDates.stream().map(LocalDate::toString).toList(), paused,
                    changes.stream().map(ChangeView::of).toList(), p.getTargetSheetId());
        }
    }

    /** A change of a plan's amount as the screen shows it: the day it was made and the new amount with two decimals. */
    public record ChangeView(String date, String amount) {
        static ChangeView of(PlanChange c) {
            return new ChangeView(c.getChangedOn().toString(), c.getAmount().setScale(2, RoundingMode.UNNECESSARY).toPlainString());
        }
    }

    /** A plan's new amount: 0.00 or more with up to two decimals, as the plan form takes it. */
    public record AmountForm(@NotNull @Pattern(regexp = "\\s*\\d{1,10}(\\.\\d{1,2})?\\s*") String amount) {}

    /** An amount the claim form accepts without a correction (0.00 or more, up to two decimals), a start date (blank:
     *  the sheet's today), either every N days (a whole number, at least 1) or a day of the month (1 to 31) — the other
     *  blank — and an end date. */
    public record PlanForm(@NotNull @Pattern(regexp = "\\s*\\d{1,10}(\\.\\d{1,2})?\\s*") String amount,
                           @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2})?\\s*") String start,
                           @Pattern(regexp = "\\s*(\\d{1,6})?\\s*") String every,
                           @Pattern(regexp = "\\s*(\\d{1,6})?\\s*") String day,
                           @NotBlank @Pattern(regexp = "\\s*\\d{4}-\\d{2}-\\d{2}\\s*") String end,
                           @Pattern(regexp = "\\s*([A-Za-z0-9._-]{1,200})?\\s*") String sheet) {}

    /** How many claims a press of the generate button made. */
    public record Generated(int made) {}

    private static final String ID = "[A-Za-z0-9._-]{1,200}";

    private final PlanService service;

    public PlanController(PlanService service) {
        this.service = service;
    }

    @GetMapping("/plans")
    public List<PlanView> list(@PathVariable @Pattern(regexp = ID) String sheet, HttpSession session) {
        CurrentUser.require(session);
        return service.list(sheet).stream().map(l -> PlanView.of(l.plan(), l.generated(), l.nextDates(), l.paused(), l.changes())).toList();
    }

    @PostMapping("/people/{personId}/plans")
    public PlanView add(@PathVariable @Pattern(regexp = ID) String sheet, @PathVariable long personId,
                        @Valid @RequestBody PlanForm body, HttpSession session) {
        String user = CurrentUser.require(session);
        LocalDate start = body.start() == null || body.start().isBlank() ? null : date(body.start());
        Plan p = service.add(sheet, user, personId, new BigDecimal(body.amount().trim()), start,
                number(body.every()), number(body.day()), date(body.end()),
                body.sheet() == null || body.sheet().isBlank() ? null : body.sheet().trim());
        return PlanView.of(p, 0, service.nextDates(sheet, p), false);
    }

    /** Pause a plan from the sheet's today; refused (409) when it is already paused. */
    @PostMapping("/plans/{planId}/pause")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void pause(@PathVariable @Pattern(regexp = ID) String sheet, @PathVariable long planId, HttpSession session) {
        service.pause(sheet, CurrentUser.require(session), planId);
    }

    /** Resume a paused plan from the sheet's today; refused (409) when it is not paused. */
    @PostMapping("/plans/{planId}/resume")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void resume(@PathVariable @Pattern(regexp = ID) String sheet, @PathVariable long planId, HttpSession session) {
        service.resume(sheet, CurrentUser.require(session), planId);
    }

    /** Change a plan's amount from the sheet's today; refused (400, nothing written) when the amount is not 0.00 or
     *  more with up to two decimals. */
    @PostMapping("/plans/{planId}/amount")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void changeAmount(@PathVariable @Pattern(regexp = ID) String sheet, @PathVariable long planId,
                             @Valid @RequestBody AmountForm body, HttpSession session) {
        service.changeAmount(sheet, CurrentUser.require(session), planId, new BigDecimal(body.amount().trim()));
    }

    @PostMapping("/plans/generate")
    public Generated generate(@PathVariable @Pattern(regexp = ID) String sheet, HttpSession session) {
        String user = CurrentUser.require(session);
        return new Generated(service.generate(sheet, user));
    }

    private static Integer number(String text) {
        return text == null || text.isBlank() ? null : Integer.valueOf(text.trim());
    }

    private static LocalDate date(String text) {
        try {
            return LocalDate.parse(text.trim());
        } catch (DateTimeParseException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "not a date");
        }
    }
}
