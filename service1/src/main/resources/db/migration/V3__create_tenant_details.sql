-- Create tenant_details table
CREATE TABLE tenant_details (
    id BIGINT PRIMARY KEY,
    tenant_name VARCHAR(255),
    contact_number VARCHAR(50),
    email VARCHAR(255),
    property_id BIGINT
);

-- Optional: Add foreign key constraint to property_details
ALTER TABLE tenant_details
ADD CONSTRAINT fk_property
FOREIGN KEY (property_id)
REFERENCES property_details(id);

-- Optional: Add index on tenant_name for faster searches
CREATE INDEX idx_tenant_name ON tenant_details(tenant_name);
