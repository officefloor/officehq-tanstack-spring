-- The sheet's fiscal year start month (1 to 12; null: 1, January; not dated). A period shows the fiscal
-- year its from-date falls in, named FY<yyyy> by the calendar year of the fiscal year's first day.
ALTER TABLE sheet ADD COLUMN fiscal_start_month INT;
