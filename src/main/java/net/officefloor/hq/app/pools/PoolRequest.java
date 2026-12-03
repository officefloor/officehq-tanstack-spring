package net.officefloor.hq.app.pools;

/** The pool form: its name (trimmed; blank is refused). */
public record PoolRequest(String name) {
}
