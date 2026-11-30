-- The permission matrix: for an action (open, settle, void, reassign, close, reopen), the roles that
-- may take it, a comma separated list. Not dated. An action with no row (or a blank list) keeps the
-- standing rule: open, settle, void and close by clerk and steward; reassign and reopen by steward.
CREATE TABLE sheet_permission (
    sheet_id VARCHAR(255) NOT NULL,
    action_name VARCHAR(20) NOT NULL,
    roles VARCHAR(200) NOT NULL,
    PRIMARY KEY (sheet_id, action_name)
);
