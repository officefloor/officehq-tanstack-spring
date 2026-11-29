package net.officefloor.hq.app.claims;

import java.util.Arrays;
import java.util.Optional;

/** The kind of a claim's proof: a receipt (when none is chosen) or a photo. */
public enum ProofKind {
    RECEIPT("receipt"),
    PHOTO("photo");

    private final String label;

    ProofKind(String label) {
        this.label = label;
    }

    /** The kind as shown and written: lower case. */
    public String label() {
        return label;
    }

    /** The kind a label names; empty when none. */
    public static Optional<ProofKind> of(String label) {
        return Arrays.stream(values()).filter(k -> k.label.equals(label)).findFirst();
    }
}
