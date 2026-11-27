package net.officefloor.hq.app.sheet;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.Pattern;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets")
@Validated
public class SheetController {

    private static final List<String> GRADES = List.of("A", "B", "C");

    /**
     * The sheet: its today, its clerk limit (two decimals; null: no limit), its floor (two decimals)
     * its terms (days), its late percent (two decimals) and its policy date (null: the sheet's today).
     */
    public record SheetView(String id, LocalDate today, String clerkLimit, String floor, int terms,
            String latePct, LocalDate policyDate, LocalDate periodNumberingFrom, Map<String, Integer> gradeTerms,
            String cap) {
        static SheetView of(Sheet s) {
            Map<String, Integer> gradeTerms = new LinkedHashMap<>();
            for (String g : GRADES) {
                gradeTerms.put(g, s.getGradeTerms(g));
            }
            return new SheetView(s.getId(), s.getToday(),
                    s.getClerkLimit() == null ? null : s.getClerkLimit().setScale(2).toPlainString(),
                    s.getFloor().setScale(2).toPlainString(), s.getTerms(),
                    s.getLatePct().setScale(2).toPlainString(), s.getPolicyDate(),
                    s.getPeriodNumberingFrom(), gradeTerms,
                    s.getCap() == null ? null : s.getCap().setScale(2).toPlainString());
        }
    }

    /** A setting's new value; for the clerk limit an amount of 0.00 or more, up to two decimals, or blank: no limit. */
    public record SettingForm(
            @Size(max = 30) @Pattern(regexp = "\\s*(\\d{1,15}(\\.\\d{1,2})?)?\\s*") String value,
            @NotBlank @Size(max = 100) String by) {

        BigDecimal limitValue() {
            return value == null || value.isBlank() ? null
                    : new BigDecimal(value.trim()).setScale(2, RoundingMode.UNNECESSARY);
        }
    }

    /** The floor's (or late percent's) new value: 0.00 or more, up to two decimals. */
    public record FloorForm(
            @NotNull @Size(max = 30) @Pattern(regexp = "\\s*\\d{1,15}(\\.\\d{1,2})?\\s*") String value,
            @NotBlank @Size(max = 100) String by) {

        BigDecimal floorValue() {
            return new BigDecimal(value.trim()).setScale(2, RoundingMode.UNNECESSARY);
        }
    }

    /** The terms' new value: a whole number of days, 0 to 36500. */
    public record TermsForm(
            @NotNull @Size(max = 30) @Pattern(regexp = "\\s*\\d{1,5}\\s*") String value,
            @NotBlank @Size(max = 100) String by) {

        @AssertTrue(message = "terms must be 0 to 36500 days")
        public boolean isInRange() {
            return value == null || !value.trim().matches("\\d{1,5}") || termsValue() <= 36500;
        }

        int termsValue() {
            return Integer.parseInt(value.trim());
        }
    }

    /** A grade's terms' new value: a whole number of days, 0 to 36500, or blank: the sheet's terms. */
    public record GradeTermsForm(
            @Size(max = 30) @Pattern(regexp = "\\s*(\\d{1,5})?\\s*") String value,
            @NotBlank @Size(max = 100) String by) {

        @AssertTrue(message = "terms must be 0 to 36500 days")
        public boolean isInRange() {
            return value == null || !value.trim().matches("\\d{1,5}") || termsValue() <= 36500;
        }

        Integer termsValue() {
            return value == null || value.isBlank() ? null : Integer.valueOf(value.trim());
        }
    }

    /** A date setting's new value (the policy date, period numbering from): a date (yyyy-mm-dd), or blank: the sheet's today. */
    public record DateForm(
            @Size(max = 30) @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2})?\\s*") String value,
            @NotBlank @Size(max = 100) String by) {

        @AssertTrue(message = "the date must be a date")
        public boolean isDate() {
            try {
                dateValue();
                return true;
            } catch (RuntimeException e) {
                return false;
            }
        }

        LocalDate dateValue() {
            return value == null || value.isBlank() ? null : LocalDate.parse(value.trim());
        }
    }

    public record SetToday(@NotNull LocalDate today, @NotBlank @Size(max = 100) String by) {
    }

    private final SheetService service;

    public SheetController(SheetService service) {
        this.service = service;
    }

    /** Load (and, the first time, start) the sheet with this id. */
    @PostMapping("/{id}/load")
    public SheetView load(@PathVariable @NotBlank @Size(max = 100) String id) {
        return SheetView.of(service.load(id.trim()));
    }

    /** The sheet as the store holds it now. */
    @GetMapping("/{id}")
    public SheetView get(@PathVariable @NotBlank @Size(max = 100) String id) {
        return SheetView.of(service.load(id.trim()));
    }

    /** Change the sheet's today. */
    @PutMapping("/{id}/today")
    public SheetView setToday(@PathVariable @NotBlank @Size(max = 100) String id,
            @Valid @RequestBody SetToday body) {
        return SheetView.of(service.setToday(id.trim(), body.today(), body.by().trim()));
    }

    /** Change the sheet's clerk limit. */
    @PutMapping("/{id}/settings/clerk-limit")
    public SheetView setClerkLimit(@PathVariable @NotBlank @Size(max = 100) String id,
            @Valid @RequestBody SettingForm body) {
        return SheetView.of(service.setClerkLimit(id.trim(), body.limitValue(), body.by().trim()));
    }

    /** Change the sheet's cap (blank: no cap). */
    @PutMapping("/{id}/settings/cap")
    public SheetView setCap(@PathVariable @NotBlank @Size(max = 100) String id,
            @Valid @RequestBody SettingForm body) {
        return SheetView.of(service.setCap(id.trim(), body.limitValue(), body.by().trim()));
    }

    /** Change the sheet's floor. */
    @PutMapping("/{id}/settings/floor")
    public SheetView setFloor(@PathVariable @NotBlank @Size(max = 100) String id,
            @Valid @RequestBody FloorForm body) {
        return SheetView.of(service.setFloor(id.trim(), body.floorValue(), body.by().trim()));
    }

    /** Change the sheet's late percent. */
    @PutMapping("/{id}/settings/late-pct")
    public SheetView setLatePct(@PathVariable @NotBlank @Size(max = 100) String id,
            @Valid @RequestBody FloorForm body) {
        return SheetView.of(service.setLatePct(id.trim(), body.floorValue(), body.by().trim()));
    }

    /** Change the sheet's terms (days). */
    @PutMapping("/{id}/settings/terms")
    public SheetView setTerms(@PathVariable @NotBlank @Size(max = 100) String id,
            @Valid @RequestBody TermsForm body) {
        return SheetView.of(service.setTerms(id.trim(), body.termsValue(), body.by().trim()));
    }

    /** Give a grade (A, B or C) its own terms (days), or blank: the sheet's terms. */
    @PutMapping("/{id}/settings/terms-{grade:[ABC]}")
    public SheetView setGradeTerms(@PathVariable @NotBlank @Size(max = 100) String id,
            @PathVariable String grade, @Valid @RequestBody GradeTermsForm body) {
        return SheetView.of(service.setGradeTerms(id.trim(), grade, body.termsValue(), body.by().trim()));
    }

    /** Change the sheet's policy date (blank: the sheet's today). */
    @PutMapping("/{id}/settings/policy-date")
    public SheetView setPolicyDate(@PathVariable @NotBlank @Size(max = 100) String id,
            @Valid @RequestBody DateForm body) {
        return SheetView.of(service.setPolicyDate(id.trim(), body.dateValue(), body.by().trim()));
    }

    /** Change the sheet's period numbering from-date (blank: off). */
    @PutMapping("/{id}/settings/period-numbering-from")
    public SheetView setPeriodNumberingFrom(@PathVariable @NotBlank @Size(max = 100) String id,
            @Valid @RequestBody DateForm body) {
        return SheetView.of(service.setPeriodNumberingFrom(id.trim(), body.dateValue(), body.by().trim()));
    }
}
