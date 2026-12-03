package net.officefloor.hq.app.people;

/** Move a person one place in the list: {@code up} or {@code down}. */
public record MoveRequest(String direction) {
}
