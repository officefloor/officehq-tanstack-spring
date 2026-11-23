-- A voided claim now keeps the number it was given when opened (still never reused), and only a
-- DRAFT claim can be edited. No schema change is needed: claim_number stays nullable for drafts.
-- Claims voided before this change gave up their number and stay without one.
SELECT 1;
