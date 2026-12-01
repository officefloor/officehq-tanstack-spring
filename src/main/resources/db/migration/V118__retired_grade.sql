-- The sheet's retired grades: one row per grade retired. A retired grade cannot be chosen for anyone.
CREATE TABLE retired_grade (
    id       BIGINT AUTO_INCREMENT PRIMARY KEY,
    sheet_id VARCHAR(200) NOT NULL REFERENCES sheet (id),
    grade    VARCHAR(1)   NOT NULL,
    CONSTRAINT retired_grade_once UNIQUE (sheet_id, grade)
);
CREATE TRIGGER retired_grade_history AFTER INSERT, UPDATE, DELETE ON retired_grade FOR EACH ROW
    CALL 'net.officefloor.hq.app.history.RowHistoryTrigger';
