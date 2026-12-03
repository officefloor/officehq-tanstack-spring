-- A sheet's children (the sheets naming it as their parent) are looked up for its consolidated figures.
CREATE INDEX sheet_parent_parent_id ON sheet_parent (parent_id);
