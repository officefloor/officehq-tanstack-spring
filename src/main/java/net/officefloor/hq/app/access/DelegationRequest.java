package net.officefloor.hq.app.access;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** The delegate form: a user name, a from-date (blank: the sheet's today) and a to-date (blank: the from-date). */
public record DelegationRequest(@NotBlank @Size(max = 200) String user, String from, String to) {
}
