-- A number taken from a claim when it was re-dated into another period's series: it is never given
-- out again, so the series' next number counts past it.
CREATE TABLE claim_number_retired (
    sheet_id VARCHAR(255) NOT NULL,
    series   VARCHAR(255) NOT NULL,
    seq      BIGINT NOT NULL,
    PRIMARY KEY (sheet_id, series, seq)
);
