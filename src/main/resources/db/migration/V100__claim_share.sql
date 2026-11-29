-- A claim shared with other people on its sheet: each holder (a person other than the claim's own) and the percent of
-- the claim's due that is theirs (two decimals, more than 0.00; the shares together at most 100.00), in the order
-- they were added.
CREATE TABLE claim_share (
    claim_id  BIGINT        NOT NULL REFERENCES claim (id),
    position  INT           NOT NULL,
    person_id BIGINT        NOT NULL,
    share     NUMERIC(5, 2) NOT NULL,
    PRIMARY KEY (claim_id, position)
);
