package net.officefloor.hq.app.history;

import jakarta.persistence.PostPersist;
import jakarta.persistence.PostRemove;
import jakarta.persistence.PostUpdate;
import org.springframework.beans.factory.ObjectProvider;

/**
 * Journals every change to an entity it is attached to (see {@link HistoryService}): after each
 * insert, update and delete, a snapshot of the row is recorded, stamped with the sheet's today.
 */
public class HistoryListener {

    private final ObjectProvider<HistoryService> history;

    public HistoryListener(ObjectProvider<HistoryService> history) {
        this.history = history;
    }

    @PostPersist
    @PostUpdate
    public void changed(Object entity) {
        history.getObject().record(entity, false);
    }

    @PostRemove
    public void removed(Object entity) {
        history.getObject().record(entity, true);
    }
}
