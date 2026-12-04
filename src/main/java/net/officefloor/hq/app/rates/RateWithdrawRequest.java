package net.officefloor.hq.app.rates;

import jakarta.validation.constraints.NotNull;

/** The rate to withdraw: its grade and from-date (yyyy-MM-dd; blank or null for the one with none). */
public record RateWithdrawRequest(@NotNull String grade, String from) {
}
