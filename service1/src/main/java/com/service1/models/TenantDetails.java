package com.service1.models;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Data;

@Entity
@Table(name = "tenant_details")
@Data
public class TenantDetails {

    @Id
    private Long id;

    private String tenantName;
    private String contactNumber;
    private String email;
    private Long propertyId; // Foreign key to property_details.id (optional FK enforcement)
}

