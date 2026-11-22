package net.officefloor.hq.app.access;

/**
 * A user's role on a sheet. Any name without an assigned role is a clerk. A viewer sees everything
 * and may change nothing.
 */
public enum Role {
    clerk, steward, viewer
}
