package net.officefloor.hq.app.session;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** A sign-in: just a name, no password. */
public record SignInRequest(@NotBlank @Size(max = 100) String name) {
}
