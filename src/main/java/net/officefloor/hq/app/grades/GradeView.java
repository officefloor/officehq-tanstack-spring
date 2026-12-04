package net.officefloor.hq.app.grades;

/** A grade as the screen sees it: its code and whether it is retired on the sheet. */
public record GradeView(String grade, boolean retired) {
}
