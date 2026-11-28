package net.officefloor.hq.app.people;

import net.officefloor.hq.app.audit.SheetChange;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Tells each user watching a person that one of the person's claims was settled, approved or re-settled. */
@Service
public class WatchNotices {

    /** One watcher told of a claim: {@code NOTIFY user=<watcher> person=<name> number=<number>}. */
    public record Notified(String sheetId, String user, String watcher, String person, String number)
            implements SheetChange {
        @Override public String event() { return "NOTIFY"; }
        @Override public String fields() { return "user=" + watcher + " person=" + person + " number=" + number; }
        @Override public boolean reportsFigures() { return true; }
    }

    private final PersonWatchRepository watches;
    private final ApplicationEventPublisher events;

    public WatchNotices(PersonWatchRepository watches, ApplicationEventPublisher events) {
        this.watches = watches;
        this.events = events;
    }

    /** Publish one NOTIFY per user watching the person, in the order they started watching. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void notifyWatchers(String sheetId, String user, Person person, String number) {
        for (PersonWatch w : watches.findBySheetIdAndPersonIdOrderByIdAsc(sheetId, person.getId())) {
            events.publishEvent(new Notified(sheetId, user, w.getUserName(), person.getName(), number));
        }
    }
}
