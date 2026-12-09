package com.classroombooking.domain.model;

import java.util.UUID;

/** An individual customer that rents training classrooms. */
public record IndividualCustomer(UUID id, String name, String email, long customerNumber) implements Customer {
    public IndividualCustomer(UUID id, String name, String email) {
        this(id, name, email, 0);
    }
}
