package net.officefloor.hq.app.session;

/** Who is signed in on this browser session; {@code user} is null when no one is. */
public record SessionView(String user) {
}
