-- V2__add_fields_and_index.sql

-- Add new columns
ALTER TABLE property_details
ADD COLUMN built_year INT;

ALTER TABLE property_details
ADD COLUMN property_type VARCHAR(100);

-- Add index on owner_name
CREATE INDEX idx_owner_name ON property_details(owner_name);
