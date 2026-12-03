-- A person's carried figure for a closed or soft-closed period, fixed when it was closed, beside
-- their due-total for it. Null for figures fixed before carried figures were kept.
ALTER TABLE period_person_total ADD COLUMN carried DECIMAL(17, 2);
