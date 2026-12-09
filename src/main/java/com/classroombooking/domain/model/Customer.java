package com.classroombooking.domain.model;

import java.util.UUID;

/** Common identity and contact contract for external company and individual customers. */
public sealed interface Customer permits CompanyCustomer, IndividualCustomer {
    UUID id();

    /** Permanent database-assigned number; zero until the customer is persisted. */
    long customerNumber();

    String name();

    String email();
}
