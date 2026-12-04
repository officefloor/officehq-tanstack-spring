package net.officefloor.hq.app.plans;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** A plan's new amount, as the plan form takes one: a number with up to two decimals, 0.00 or more. */
public record PlanAmountRequest(
        @NotNull @Pattern(regexp = "\\s*(\\d{1,13}(\\.\\d{0,2})?|\\.\\d{1,2})\\s*") String amount) {
}
