-- A plan's amount can be changed. amount holds the current amount (used for claims generated from
-- then on); amount_changes lists its changes, oldest first, as "date=amount" (the sheet's today
-- when it was changed, the new amount) separated by commas.
ALTER TABLE plan ADD COLUMN amount_changes VARCHAR(4000);
