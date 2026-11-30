-- A DRAFT claim's lines: a label, a whole quantity (at least 1) and a unit amount (two decimals), shown
-- oldest first. While a claim has lines its amount is the quantities times the unit amounts added up.
CREATE TABLE claim_line (
    id       BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id VARCHAR(255)   NOT NULL,
    claim_id BIGINT         NOT NULL,
    label    VARCHAR(200)   NOT NULL,
    qty      INT            NOT NULL,
    unit     DECIMAL(17, 2) NOT NULL
);
CREATE INDEX claim_line_sheet ON claim_line (sheet_id, claim_id, id);
CREATE TRIGGER claim_line_history AFTER INSERT, UPDATE, DELETE ON claim_line FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';
