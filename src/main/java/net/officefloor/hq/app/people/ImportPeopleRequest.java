package net.officefloor.hq.app.people;

/** The import box: lines of name,grade,terms,contact (terms and contact may be absent or blank). */
public record ImportPeopleRequest(String text) {
}
