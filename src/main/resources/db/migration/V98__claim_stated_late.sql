-- The late charge a claim's last statement bound it to, with stated_due: while the claim is bound
-- (and open) it bears this late charge instead of one following the sheet's today. Null when the
-- claim is not bound, or was bound with no figure.
ALTER TABLE claim ADD COLUMN stated_late DECIMAL(14, 2);
