-- Each year-end rollover made on a sheet, kept so the last one can be undone on the day it was made:
-- who made it, on which sheet-today, the periods it generated and the opening balances it set.
CREATE TABLE rollover (
    id       BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id VARCHAR(255) NOT NULL,
    fy       INT          NOT NULL,
    made_by  VARCHAR(255) NOT NULL,
    made_on  DATE         NOT NULL,
    undone   BOOLEAN      NOT NULL DEFAULT FALSE
);
CREATE INDEX rollover_sheet ON rollover (sheet_id);

CREATE TABLE rollover_period (
    rollover_id BIGINT NOT NULL REFERENCES rollover (id),
    period_id   BIGINT NOT NULL,
    PRIMARY KEY (rollover_id, period_id)
);

CREATE TABLE rollover_opening (
    rollover_id BIGINT         NOT NULL REFERENCES rollover (id),
    period_id   BIGINT         NOT NULL,
    person_id   BIGINT         NOT NULL,
    amount      DECIMAL(16, 2) NOT NULL,
    PRIMARY KEY (rollover_id, period_id, person_id)
);
