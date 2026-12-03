package net.officefloor.hq.app.sheet;

import jakarta.validation.constraints.Size;

/** The id of the sheet to clone to: one never used (blank: refused). */
public record CloneSheetRequest(@Size(max = 200) String to) {
}
