package net.officefloor.hq.app.claims;

import jakarta.validation.constraints.Pattern;

/** Adding a proof: its kind, receipt or photo; null or blank when none is chosen (then a receipt). */
public record ProofRequest(@Pattern(regexp = "\\s*((receipt|photo)\\s*)?") String kind) {
}
