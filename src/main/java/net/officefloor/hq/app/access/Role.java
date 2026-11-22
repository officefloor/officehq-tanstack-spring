package net.officefloor.hq.app.access;

/**
 * A user's role on a sheet. Any name without an assigned role is a clerk. A viewer sees everything
 * and may change nothing. A restricted user acts as a clerk in every rule, but sees on the people list
 * only the people of the crews they lead or belong to (by a person with the user's name) and that
 * person themselves.
 */
public enum Role {
    clerk, steward, viewer, restricted
}
