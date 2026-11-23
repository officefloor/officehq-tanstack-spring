-- The permission matrix: for an action (open, settle, void, reassign, close, reopen), the roles
-- that may take it, a comma separated list of role codes. An action with no row (or a blank list)
-- keeps the standing rule: open, settle, void and close by clerk and steward; reassign and reopen
-- by steward. Not dated.
CREATE TABLE sheet_permission (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id    VARCHAR(200) NOT NULL REFERENCES sheet (id),
    perm_action VARCHAR(20)  NOT NULL,
    roles       VARCHAR(200) NOT NULL,
    CONSTRAINT sheet_permission_sheet_action UNIQUE (sheet_id, perm_action)
);
