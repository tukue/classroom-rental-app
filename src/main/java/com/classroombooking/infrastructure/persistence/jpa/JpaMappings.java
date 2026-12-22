package com.classroombooking.infrastructure.persistence.jpa;

import com.classroombooking.domain.model.Booking;
import com.classroombooking.domain.model.BookingUser;
import com.classroombooking.domain.model.Classroom;
import com.classroombooking.domain.model.CompanyCustomer;
import com.classroombooking.domain.model.Customer;
import com.classroombooking.domain.model.Equipment;
import com.classroombooking.domain.model.IndividualCustomer;
import java.util.Set;
import java.util.stream.Collectors;

final class JpaMappings {
    private JpaMappings() { }

    static Customer customer(CustomerEntity entity) {
        long number = entity.customerNumber == null ? 0 : entity.customerNumber;
        return switch (entity.customerType) {
            case "COMPANY" -> new CompanyCustomer(entity.id, entity.name, entity.email, number);
            case "INDIVIDUAL" -> new IndividualCustomer(entity.id, entity.name, entity.email, number);
            default -> throw new IllegalStateException("Unknown customer type in database.");
        };
    }

    static CustomerEntity customerEntity(Customer customer) {
        String type;
        if (customer instanceof CompanyCustomer) type = "COMPANY";
        else if (customer instanceof IndividualCustomer) type = "INDIVIDUAL";
        else throw new IllegalArgumentException("Unsupported customer type: " + customer.getClass().getName());
        return new CustomerEntity(customer.id(), customer.name(), customer.email(), type);
    }

    static Equipment equipment(EquipmentEntity entity) {
        return new Equipment(entity.id, entity.name);
    }

    static Classroom classroom(ClassroomEntity entity) {
        Set<Equipment> equipment = entity.equipment.stream().map(JpaMappings::equipment).collect(Collectors.toSet());
        return new Classroom(entity.id, entity.name, entity.seatingCapacity, equipment, entity.accessible);
    }

    static BookingUser bookingUser(BookingUserEntity entity) {
        return new BookingUser(entity.id, entity.name, entity.email);
    }

    static Booking booking(BookingEntity entity) {
        return new Booking(entity.id, entity.customerId, entity.bookingUserId, entity.classroomId,
                entity.startsAt, entity.endsAt, entity.comments, entity.createdByUsername);
    }
}
