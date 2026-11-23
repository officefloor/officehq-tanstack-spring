-- A statement that came with a person merged or transferred into someone who already had their own
-- statements: it counts in their statement count but is never their last statement.
ALTER TABLE statement ADD COLUMN absorbed BOOLEAN DEFAULT FALSE NOT NULL;
