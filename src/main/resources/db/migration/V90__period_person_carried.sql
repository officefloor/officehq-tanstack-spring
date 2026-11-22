-- Each person's carried figure for a period, fixed with their due-total for it when the period was
-- closed or soft-closed (null on rows fixed before carried figures were: those stay live).
ALTER TABLE period_person_total ADD COLUMN carried DECIMAL(16, 2);
