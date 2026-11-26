-- Whether the claim was deferred while a statement bound it: its deferral waits for the binding to
-- end, and then applies whatever its status has become since (a claim settled while bound included).
ALTER TABLE claim ADD COLUMN deferred_bound BOOLEAN DEFAULT FALSE NOT NULL;
