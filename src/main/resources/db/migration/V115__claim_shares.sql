-- The people a claim is shared with and their shares, in the order shared: "personId:share,..."; null for none.
ALTER TABLE claim ADD COLUMN shares VARCHAR(4000);
