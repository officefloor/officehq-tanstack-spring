-- The users watching a person: each user at most once per person, in the order they started watching
-- (the id); stopping removes the row.
CREATE TABLE person_watch (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    person_id BIGINT NOT NULL REFERENCES person (id),
    user_name VARCHAR(100) NOT NULL,
    CONSTRAINT person_watch_unique UNIQUE (person_id, user_name)
);
