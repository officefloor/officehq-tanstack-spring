package net.officefloor.hq.app.people;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * The person form: a name (required), a grade (A, B or C) and the date it applies from
 * (yyyy-mm-dd; blank: the sheet's today; a new person's grade applies from the beginning of time);
 * the person's own terms (a whole number of days, 0 or more; blank: none) and the date they apply
 * from (yyyy-mm-dd; blank: the beginning of time); a contact (blank: none);
 * tags (comma separated; each trimmed and lower-cased, blanks and repeats dropped);
 * an edit also carries the version of the person the editor loaded.
 */
public record PersonRequest(
        @NotBlank @Size(max = 200) String name,
        @NotNull @Pattern(regexp = "[A-Z]{1,3}") String grade,
        Long version,
        String gradeFrom,
        @Pattern(regexp = "\\s*(\\d{1,5}\\s*)?") String terms,
        @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2}\\s*)?") String termsFrom,
        @Size(max = 200) String contact,
        @Size(max = 4000) String tags) {

    /** The tags the form gave as kept: normalised and sorted; empty when none. */
    public java.util.List<String> tagsValue() {
        return Person.tagsOf(tags);
    }

    /** The contact the form gave as kept; null when blank (none). */
    public String contactValue() {
        return Person.contactOf(contact);
    }

    /** The terms the form gave in days; null when blank (none). */
    public Integer termsValue() {
        String t = terms == null ? "" : terms.strip();
        return t.isEmpty() ? null : Integer.valueOf(t);
    }
}
