package net.officefloor.hq.app.people;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * The person form: a name (required) and a grade (A, B or C); an edit also carries the version of
 * the person the editor loaded.
 */
public record PersonRequest(
        @NotBlank @Size(max = 200) String name,
        @NotNull @Pattern(regexp = "[ABC]") String grade,
        Long version) {
}
