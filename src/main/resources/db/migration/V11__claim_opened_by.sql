-- Who opened a claim (the signed-in user who moved it from DRAFT to OPEN); empty while a draft.
-- Four eyes: that user may not settle it.
ALTER TABLE claim ADD COLUMN opened_by VARCHAR(100);
