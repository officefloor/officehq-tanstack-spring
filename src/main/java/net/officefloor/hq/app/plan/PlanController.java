package net.officefloor.hq.app.plan;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.access.AccessService;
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

    private static final String NUMBER = "\\s*(\\d{1,9})?\\s*";
    private static final String DATE = "\\s*(\\d{4}-\\d{2}-\\d{2})?\\s*";

    /**
     * A plan as its form sends it: the amount as the claim form takes one, dates as yyyy-mm-dd (start may
     * be blank), and either every N days or a day of the month (the other blank or left out).
     */
    public record PlanRequest(@NotNull @Pattern(regexp = "\\s*\\d{1,12}(\\.\\d{1,2})?\\s*") String amount,
            @Pattern(regexp = DATE) String start, @Pattern(regexp = NUMBER) String every,
            @Pattern(regexp = NUMBER) String day,
            @NotNull @Pattern(regexp = DATE) String end, @NotBlank @Size(max = 200) String user) {

        BigDecimal amountValue() {
            return new BigDecimal(amount.strip()).setScale(2);
        }

        static Integer number(String text) {
            return text == null || text.isBlank() ? null : Integer.valueOf(text.strip());
        }

        static LocalDate date(String text) {
            if (text == null || text.isBlank()) {
                return null;
            }
            try {
                return LocalDate.parse(text.strip());
            } catch (java.time.DateTimeException e) {
                throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid date");
            }
        }
    }

    /** Who generates the plans' claims. */
    public record GenerateRequest(@NotBlank @Size(max = 200) String user) {
    }

    /** How many claims a generate made. */
    public record GenerateView(int made) {
    }

    /**
     * A plan as the screen shows it, with how many claims it has made so far and its next dates (the first
     * five after the sheet's today, on or before its end).
     */
    public record PlanView(long id, long personId, String amount, LocalDate start, Integer every, Integer day,
            LocalDate end, long generated, List<LocalDate> nextDates) {
        static final int NEXT = 5;

        static PlanView of(Plan p, long generated, LocalDate today) {
            return new PlanView(p.getId(), p.getPersonId(), p.getAmount().setScale(2).toPlainString(), p.getStart(),
                    p.getEvery(), p.getDay(), p.getEnd(), generated, p.datesAfter(today, NEXT));
        }
    }

    private final PlanService service;
    private final AccessService access;

    public PlanController(PlanService service, AccessService access) {
        this.service = service;
        this.access = access;
    }

    /** The sheet's plans, in the order they were added. */
    @GetMapping("/plans")
    public List<PlanView> list(@PathVariable String sheetId) {
        Map<Long, Long> counts = service.generated(sheetId);
        LocalDate today = service.today(sheetId);
        return service.list(sheetId).stream()
                .map(p -> PlanView.of(p, counts.getOrDefault(p.getId(), 0L), today)).toList();
    }

    /** Add a plan to a person. */
    @PostMapping("/people/{personId}/plans")
    @ResponseStatus(HttpStatus.CREATED)
    public PlanView add(@PathVariable String sheetId, @PathVariable long personId,
            @Valid @RequestBody PlanRequest request) {
        access.requireEditor(sheetId, request.user());
        Plan p = service.add(sheetId, personId, request.amountValue(), PlanRequest.date(request.start()),
                PlanRequest.number(request.every()), PlanRequest.number(request.day()), PlanRequest.date(request.end()),
                request.user());
        return PlanView.of(p, 0, service.today(sheetId));
    }

    /** Generate the claims every plan on the sheet is due. */
    @PostMapping("/plans/generate")
    public GenerateView generate(@PathVariable String sheetId, @Valid @RequestBody GenerateRequest request) {
        // Nothing due: nothing would change, so there is nothing to refuse; it made none.
        if (!service.hasDue(sheetId)) {
            return new GenerateView(0);
        }
        access.requireEditor(sheetId, request.user());
        return new GenerateView(service.generate(sheetId, request.user()));
    }
}
