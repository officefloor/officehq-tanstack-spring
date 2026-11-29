-- When each as-of record was taken (the real time): an ancestor sheet with no history of its own is shown, as of a
-- date, as it is now only when it already existed as the record of its child for that date was taken.
ALTER TABLE asof_sheet_state ADD COLUMN recorded_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP NOT NULL;
