package net.officefloor.hq.app.statements;

/**
 * The statement button's form: the date the statement is taken as of (yyyy-mm-dd, on or before the
 * sheet's today); blank takes it now.
 */
public record StatementRequest(String asOf) {
}
