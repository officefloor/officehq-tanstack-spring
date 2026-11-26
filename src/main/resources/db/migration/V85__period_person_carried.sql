-- Closing (or soft-closing) a period also fixes each person's carried figure for it at that moment,
-- beside their due-total. Reopening the period deletes the rows, so the figure is live again.
ALTER TABLE period_person_total ADD COLUMN carried DECIMAL(14, 2) DEFAULT 0 NOT NULL;
