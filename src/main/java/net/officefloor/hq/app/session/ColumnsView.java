package net.officefloor.hq.app.session;

import java.util.List;

/** The people-list columns switched off on the signed-in user's screen for a sheet. */
public record ColumnsView(List<String> hidden) {
}
