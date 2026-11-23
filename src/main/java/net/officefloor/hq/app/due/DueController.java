package net.officefloor.hq.app.due;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import net.officefloor.hq.app.person.Grade;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheet}/due")
@Validated
public class DueController {

    /**
     * Due by claim id, due-total by person id ("n/a" where the grade has no rate), the sheet's
     * due-total, due-total by period name, each claim's due-by and overdue, and the overdue count
     * and overdue-total by person and for the sheet, each person's excess over the sheet's cap,
     * each person's due-total by period name (by person id), and whether each person is active
     * (an OPEN or PENDING claim that counts dated within the 30 days up to and including today),
     * and each person's recent settled figure (their SETTLED claims' frozen dues dated within the
     * 90 days up to and including today), which their patrons' backing weighs by share; each person's
     * settled-total and open-total (their counted SETTLED, and OPEN and PENDING, claims' dues) and the
     * sheet's, everyone's added up and trimmed; the due-total of every tag ever used on the sheet, by tag; and
     * the due-total of every calendar month (yyyy-mm) any claim is dated in, by month; and the
     * classic summary: each period's due-total counting claims by their status now (closed periods:
     * the figure fixed at closing) and the sheet's due-total with no trimming; and the sheet's aged
     * buckets: the people's added up, not trimmed; and each person's score (whole number); and how
     * many claims belong to each period (by due-by), VOID and DELETED left out, by period name.
     */
    public record DueView(Map<Long, String> claims, Map<Long, String> people, String total,
            Map<String, String> periods, Map<Long, ClaimOverdueView> claimOverdue,
            Map<Long, OverdueView> peopleOverdue, OverdueView overdue, Map<Long, String> excess,
            Map<Long, Map<String, String>> peoplePeriods, Map<Long, Boolean> active,
            Map<Long, String> settledRecent, Map<Long, AgedView> aged, Map<Long, String> settled,
            Map<Long, String> open, String settledTotal, String openTotal, Map<String, String> tags,
            Map<String, String> months, Map<String, String> classicPeriods, String classicTotal,
            Map<Long, Map<String, String>> peopleCarried, AgedView agedTotal, Map<Long, String> score,
            Map<String, Integer> periodClaims) {
    }

    /** A person's counted OPEN and PENDING claims' dues by age: 0-30, 31-60 and 61+ days. */
    public record AgedView(String upTo30, String upTo60, String over60) {
        static AgedView of(DueService.Aged a) {
            return new AgedView(a.upTo30().setScale(2).toPlainString(), a.upTo60().setScale(2).toPlainString(),
                    a.over60().setScale(2).toPlainString());
        }
    }

    /** A claim's due-by (YYYY-MM-DD) and whether it is overdue. */
    public record ClaimOverdueView(String dueBy, boolean overdue) {
    }

    /** An overdue count and overdue-total. */
    public record OverdueView(int count, String total) {
        static OverdueView of(DueService.OverdueTotals o) {
            return new OverdueView(o.count(), o.total().setScale(2).toPlainString());
        }
    }

    private final DueService service;

    public DueController(DueService service) {
        this.service = service;
    }

    @GetMapping
    public DueView get(@PathVariable @NotBlank @Size(max = 100) String sheet) {
        DueService.Dues d = service.dues(sheet);
        Map<Long, ClaimOverdueView> claimOverdue = new LinkedHashMap<>();
        d.overdue().forEach((id, o) -> claimOverdue.put(id, new ClaimOverdueView(o.dueBy().toString(), o.overdue())));
        Map<Long, OverdueView> peopleOverdue = new LinkedHashMap<>();
        d.peopleOverdue().forEach((id, o) -> peopleOverdue.put(id, OverdueView.of(o)));
        Map<Long, Map<String, String>> peoplePeriods = new LinkedHashMap<>();
        d.peoplePeriods().forEach((id, byPeriod) -> peoplePeriods.put(id, shown(byPeriod)));
        Map<Long, Map<String, String>> peopleCarried = new LinkedHashMap<>();
        d.peopleCarried().forEach((id, byPeriod) -> peopleCarried.put(id, shown(byPeriod)));
        Map<Long, AgedView> aged = new LinkedHashMap<>();
        d.aged().forEach((id, a) -> aged.put(id, AgedView.of(a)));
        return new DueView(shown(d.claims()), shown(d.people()), d.total().toPlainString(),
                shown(d.periods()), claimOverdue, peopleOverdue, OverdueView.of(d.totalOverdue()), shown(d.excess()),
                peoplePeriods, d.active(), shown(d.settledRecent()), aged, shown(d.settled()), shown(d.open()),
                d.settledTotal().setScale(2).toPlainString(), d.openTotal().setScale(2).toPlainString(),
                shown(d.tags()), shown(d.months()), shown(d.classicPeriods()),
                d.classicTotal().setScale(2).toPlainString(), peopleCarried,
                AgedView.of(d.agedTotal()), scores(d), service.periodClaimCounts(sheet));
    }

    /** A rate preview: how many OPEN and PENDING claims would show a different due, and the summed difference. */
    public record PreviewView(int count, String diff) {
    }

    /** How the grade's claims' dues would change were {@code pct} its rate on every date; nothing is saved. */
    @GetMapping("/preview")
    public PreviewView preview(@PathVariable @NotBlank @Size(max = 100) String sheet, @RequestParam @NotNull Grade grade,
            @RequestParam @NotNull @DecimalMin("0.00") @DecimalMax("99999.99") @Digits(integer = 5, fraction = 2) BigDecimal pct) {
        DueService.Preview p = service.preview(sheet, grade, pct);
        return new PreviewView(p.count(), p.diff().setScale(2).toPlainString());
    }

    private static Map<Long, String> scores(DueService.Dues d) {
        Map<Long, String> out = new LinkedHashMap<>();
        d.scores().forEach((id, v) -> out.put(id, v.toPlainString()));
        return out;
    }

    private static <K> Map<K, String> shown(Map<K, BigDecimal> values) {
        Map<K, String> out = new LinkedHashMap<>();
        values.forEach((k, v) -> out.put(k, v == null ? "n/a" : v.setScale(2).toPlainString()));
        return out;
    }
}
