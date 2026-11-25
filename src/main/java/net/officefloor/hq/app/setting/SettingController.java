package net.officefloor.hq.app.setting;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.officefloor.hq.app.sheet.Sheet;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The sheet's settings: read them, and save them. */
@RestController
@RequestMapping("/api/sheets/{sheetId}/settings")
public class SettingController {

    /** The keys a save may name. */
    static final String CLERK_LIMIT = "clerk-limit";
    static final String FLOOR = "floor";
    static final String TERMS = "terms";
    static final String LATE_PCT = "late-pct";
    static final String POLICY_DATE = "policy-date";
    static final String PERIOD_NUMBERING_FROM = "period-numbering-from";
    static final String CAP = "cap";
    /** A grade's own terms: {@code terms-<grade>}. */
    static final String TERMS_A = "terms-A";
    static final String TERMS_B = "terms-B";
    static final String TERMS_C = "terms-C";

    /**
     * The settings as the form submits them. {@code keys} names the settings to save (when absent,
     * the clerk limit alone); the others are left as they are. The clerk limit is 0.00 or more
     * with at most two decimals, or null for no limit; the floor is 0.00 or more with at most two
     * decimals, and required when saved; the terms are a whole number of days, 0 or more, and
     * required when saved. Anything else is refused (400).
     */
    public record SettingsForm(
            @DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal clerkLimit,
            @DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal floor,
            @Min(0) @Max(36500) Integer terms,
            @DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal latePct,
            LocalDate policyDate,
            LocalDate periodNumberingFrom,
            @Min(0) @Max(36500) Integer termsA,
            @Min(0) @Max(36500) Integer termsB,
            @Min(0) @Max(36500) Integer termsC,
            @DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal cap,
            Set<@NotBlank String> keys,
            @NotBlank @Size(max = 100) String user) {

        Set<String> saved() {
            return keys == null ? Set.of(CLERK_LIMIT) : keys;
        }

        @AssertTrue(message = "only clerk-limit, floor, terms, terms-<grade>, late-pct, policy-date, period-numbering-from and cap can be saved")
        public boolean isKnownKeys() {
            return Set.of(CLERK_LIMIT, FLOOR, TERMS, LATE_PCT, POLICY_DATE, PERIOD_NUMBERING_FROM,
                    TERMS_A, TERMS_B, TERMS_C, CAP).containsAll(saved());
        }

        @AssertTrue(message = "a saved late percent needs a value")
        public boolean isLatePctGiven() {
            return !saved().contains(LATE_PCT) || latePct != null;
        }

        @AssertTrue(message = "saved terms need a value")
        public boolean isTermsGiven() {
            return !saved().contains(TERMS) || terms != null;
        }

        @AssertTrue(message = "a saved floor needs a value")
        public boolean isFloorGiven() {
            return !saved().contains(FLOOR) || floor != null;
        }
    }

    /**
     * The settings; {@code clerkLimit} is null when there is no limit, {@code policyDate} null when
     * none is set (the sheet's today is the policy date); {@code gradeTerms} each grade's own terms
     * (null: the grade uses the sheet's terms); {@code cap} null when there is no cap.
     */
    public record SettingsView(String clerkLimit, String floor, int terms, String latePct, LocalDate policyDate,
                               LocalDate periodNumberingFrom, Map<String, Integer> gradeTerms, String cap) {
        static SettingsView of(Sheet sheet) {
            return new SettingsView(
                    sheet.getClerkLimit() == null ? null : sheet.getClerkLimit().toPlainString(),
                    sheet.getFloor().toPlainString(),
                    sheet.getTerms(),
                    sheet.getLatePct().toPlainString(),
                    sheet.getPolicyDate(),
                    sheet.getPeriodNumberingFrom(),
                    gradeTermsOf(sheet),
                    sheet.getCap() == null ? null : sheet.getCap().toPlainString());
        }

        private static Map<String, Integer> gradeTermsOf(Sheet sheet) {
            Map<String, Integer> out = new LinkedHashMap<>();
            for (String grade : List.of("A", "B", "C")) {
                out.put(grade, sheet.getGradeTerms(grade));
            }
            return out;
        }
    }

    private final SettingService service;

    public SettingController(SettingService service) {
        this.service = service;
    }

    @GetMapping
    public SettingsView get(@PathVariable String sheetId) {
        return SettingsView.of(service.get(sheetId));
    }

    @PutMapping
    public SettingsView save(@PathVariable String sheetId, @Valid @RequestBody SettingsForm form) {
        Set<String> keys = form.saved();
        return SettingsView.of(service.save(sheetId, form.user(), new SettingService.SettingsChange(
                keys.contains(CLERK_LIMIT), form.clerkLimit(), keys.contains(FLOOR), form.floor(),
                keys.contains(TERMS), form.terms(), keys.contains(LATE_PCT), form.latePct(),
                keys.contains(POLICY_DATE), form.policyDate(),
                keys.contains(PERIOD_NUMBERING_FROM), form.periodNumberingFrom(),
                gradeTerms(keys, form), keys.contains(CAP), form.cap())));
    }

    /** The grades whose own terms the save names, each with its value (null: use the sheet's terms). */
    private static Map<String, Integer> gradeTerms(Set<String> keys, SettingsForm form) {
        Map<String, Integer> out = new LinkedHashMap<>();
        if (keys.contains(TERMS_A)) out.put("A", form.termsA());
        if (keys.contains(TERMS_B)) out.put("B", form.termsB());
        if (keys.contains(TERMS_C)) out.put("C", form.termsC());
        return out;
    }
}
