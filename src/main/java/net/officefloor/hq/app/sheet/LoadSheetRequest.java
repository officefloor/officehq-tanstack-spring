package net.officefloor.hq.app.sheet;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record LoadSheetRequest(@NotBlank @Size(max = 200) String id) {
}
