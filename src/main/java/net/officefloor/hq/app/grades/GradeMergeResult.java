package net.officefloor.hq.app.grades;

/** A grade merge done: the grade merged, the grade it went into, and how many people were changed. */
public record GradeMergeResult(String from, String into, int changed) {
}
