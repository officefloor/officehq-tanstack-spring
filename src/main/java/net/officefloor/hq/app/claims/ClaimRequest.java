package net.officefloor.hq.app.claims;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * The claim form: an amount (required; a number with up to two decimals; negative only for a correction), a date
 * (yyyy-MM-dd; blank takes the sheet's entry date while one is set, else its today), a note (may be empty) and, for a correction (a
 * negative amount), the number of the SETTLED claim of the same person it corrects, and an external
 * reference (blank: none; unique on the sheet regardless of case), and its tags (comma separated; each
 * trimmed and lower-cased, blanks and repeats dropped).
 */
public record ClaimRequest(
        @NotNull @Pattern(regexp = "\\s*-?(\\d{1,13}(\\.\\d{0,2})?|\\.\\d{1,2})\\s*") String amount,
        String date,
        @Size(max = 1000) String note,
        String corrects,
        @Size(max = 1000) String ref,
        @Size(max = 4000) String tags) {

    /** The form without an external reference. */
    public ClaimRequest(String amount, String date, String note, String corrects) {
        this(amount, date, note, corrects, null, null);
    }

    /** The form without tags. */
    public ClaimRequest(String amount, String date, String note, String corrects, String ref) {
        this(amount, date, note, corrects, ref, null);
    }
}
