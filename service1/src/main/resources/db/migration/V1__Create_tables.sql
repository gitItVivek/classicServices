-- V1__create_property_details.sql
CREATE TABLE property_details (
    id BIGINT PRIMARY KEY,
    property_id VARCHAR(255),
    address VARCHAR(500),
    owner_name VARCHAR(255),
    market_value DOUBLE PRECISION
);
