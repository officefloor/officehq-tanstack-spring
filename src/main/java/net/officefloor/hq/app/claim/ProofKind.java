package net.officefloor.hq.app.claim;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** The kind of a proof added to a claim; receipt when none is chosen. */
public enum ProofKind {
    RECEIPT, PHOTO;

    /** The kind as written and shown: lower case. */
    public String code() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** The kind of the code; null when it is no kind. */
    public static ProofKind of(String code) {
        for (ProofKind k : values()) {
            if (k.code().equals(code == null ? null : code.trim())) {
                return k;
            }
        }
        return null;
    }

    /** The kinds of a comma separated list; null when an entry is no kind. Blank entries are skipped. */
    public static List<ProofKind> listOf(String list) {
        List<ProofKind> kinds = new ArrayList<>();
        if (list == null) {
            return kinds;
        }
        for (String part : list.split(",")) {
            if (part.isBlank()) {
                continue;
            }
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
