package com.service1.models;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import lombok.Data;

@Entity
@Data
public class PropertyDetails {

    @Id
    private Long id;

    private String propertyId;
    private String address;
    private String ownerName;
    private double marketValue;

    // New fields
    private int builtYear;
    private String propertyType;


}
