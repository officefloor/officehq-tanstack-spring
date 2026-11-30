package net.officefloor.hq.app.claim;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** The kind of a proof: a receipt (when none is chosen) or a photo. */
public enum ProofKind {
    RECEIPT, PHOTO;

    /** The kind as written in a setting, the audit file and the screen. */
    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** The kind with this key; null when it is no kind. */
    public static ProofKind of(String key) {
        if (key == null) {
            return null;
        }
        for (ProofKind k : values()) {
            if (k.key().equals(key.trim())) {
                return k;
            }
        }
        return null;
    }

    /** The kinds of a comma separated list, in order, each once; null when an entry is no kind. */
    public static List<ProofKind> listOf(String list) {
        List<ProofKind> kinds = new ArrayList<>();
        if (list == null || list.isBlank()) {
            return kinds;
        }
        for (String part : list.split(",")) {
            ProofKind k = of(part);
            if (k == null) {
                return null;
            }
            if (!kinds.contains(k)) {
                kinds.add(k);
            }
        }
        return kinds;
    }
}
