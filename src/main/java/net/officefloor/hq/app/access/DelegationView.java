package net.officefloor.hq.app.access;

/** A delegation as the screen sees it: the user, the dates (yyyy-mm-dd) and the steward who made it. */
public record DelegationView(long id, String user, String from, String to, String by) {

    static DelegationView of(Delegation d) {
        return new DelegationView(d.getId(), d.getUser(), d.getFrom().toString(), d.getTo().toString(),
                d.getDelegatedBy());
    }
}
