package com.classroombooking.infrastructure.persistence.jpa;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.util.UUID;

@Entity
@Table(name = "customers")
class CustomerEntity {
    @Id
    @Column(name = "customer_id", nullable = false)
    UUID id;

    @Column(name = "display_name", nullable = false, length = 200)
    String name;

    @Column(nullable = false, unique = true, length = 320)
    String email;

    @Column(name = "customer_type", nullable = false, length = 20)
    String customerType;

    @Column(name = "customer_number", nullable = false, unique = true, insertable = false, updatable = false)
    Long customerNumber;

    @Version
    @Column(nullable = false)
    long version;

    protected CustomerEntity() { }

    CustomerEntity(UUID id, String name, String email, String customerType) {
        this.id = id;
        this.name = name;
        this.email = email;
        this.customerType = customerType;
    }
}
