-- Who last edited a claim (through the claim form or the row's amount entry). Null for a claim
-- never edited. Like its opener, the claim's last editor cannot settle or approve it (four eyes).
ALTER TABLE claim ADD COLUMN edited_by VARCHAR(100);
