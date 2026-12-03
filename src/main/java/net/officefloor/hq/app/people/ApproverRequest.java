package net.officefloor.hq.app.people;

/** Name the user who may approve or reject the person's PENDING claims (blank: none). */
public record ApproverRequest(String user) {
}
