-- A user's watch on a person: per signed-in user, at most one per person. The id gives the order
-- the watchers started watching; stopping deletes the row, so watching again starts anew.
CREATE TABLE person_watch (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id   VARCHAR(100) NOT NULL REFERENCES sheet (id),
    person_id  BIGINT       NOT NULL REFERENCES person (id),
    user_name  VARCHAR(100) NOT NULL,
    CONSTRAINT person_watch_unique UNIQUE (person_id, user_name)
);
CREATE INDEX person_watch_sheet_idx ON person_watch (sheet_id, user_name);
