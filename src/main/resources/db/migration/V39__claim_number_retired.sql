-- A per-period number a claim gave up when it was re-dated into another period: the sequence (P<period id> or X)
-- and its place in it. It is never given out again: the next number of a sequence is after every claim's and every
-- retired place in it.
CREATE TABLE claim_number_retired (
    id           BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id     VARCHAR(200) NOT NULL REFERENCES sheet (id),
    number_seq   VARCHAR(40)  NOT NULL,
    number_in_seq INT         NOT NULL
);
CREATE INDEX claim_number_retired_seq ON claim_number_retired (sheet_id, number_seq);
