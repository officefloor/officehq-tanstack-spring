package net.officefloor.hq.app.access;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** The role form: a user name and a role (clerk or steward; anything else is refused). */
public record RoleRequest(@NotBlank @Size(max = 200) String user, @NotBlank String role) {
}
