-- A claim's shares: another person on the sheet holding a part (a percent, two decimals) of the
-- claim's due. Each holder's due-total counts their part; the claim's own person's counts the rest.
CREATE TABLE claim_share (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id  VARCHAR(255)  NOT NULL,
    claim_id  BIGINT        NOT NULL,
    person_id BIGINT        NOT NULL,
    share     DECIMAL(5, 2) NOT NULL
);
CREATE INDEX claim_share_sheet ON claim_share (sheet_id, claim_id, id);
CREATE TRIGGER claim_share_history AFTER INSERT, UPDATE, DELETE ON claim_share FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';
