package net.officefloor.hq.app.claim;

import java.util.List;

/** The kinds a proof may be: receipt (the default, when none is chosen) or photo. */
public final class ProofKind {

    public static final String RECEIPT = "receipt";
    public static final String PHOTO = "photo";

    /** Every kind, in the order shown. */
    public static final List<String> ALL = List.of(RECEIPT, PHOTO);

    private ProofKind() {}
}
