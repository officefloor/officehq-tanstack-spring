package net.officefloor.hq.app.claims;

/** The date (yyyy-MM-dd) an OPEN claim is deferred until; it must be after the sheet's today. */
public record DeferRequest(String until) {
}
