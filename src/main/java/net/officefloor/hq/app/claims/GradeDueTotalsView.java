package net.officefloor.hq.app.claims;

import java.util.Map;

/** Whether a sheet exists, and per grade with anyone on it its summary due-total (two decimals). */
public record GradeDueTotalsView(boolean exists, Map<String, String> grades) {
}
