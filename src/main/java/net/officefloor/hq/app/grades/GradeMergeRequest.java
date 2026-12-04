package net.officefloor.hq.app.grades;

/** Merge grade {@code from} into grade {@code into}. */
public record GradeMergeRequest(String from, String into) {
}
