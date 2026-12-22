package com.classroombooking.infrastructure.persistence.jpa;

import com.classroombooking.domain.model.BookingUser;
import jakarta.persistence.EntityManager;

/** Serializes creation of a booking contact by email within the current PostgreSQL transaction. */
final class JpaBookingUsers {
    private JpaBookingUsers() { }

    static BookingUserEntity findOrCreate(EntityManager entityManager, BookingUser bookingUser) {
        // The lock key is derived from email, so different classroom transactions cannot race
        // while inserting the same unique booking_users.email value. Hash collisions only serialize
        // unrelated emails; they cannot compromise correctness.
        entityManager.createNativeQuery("select pg_advisory_xact_lock(hashtextextended(:email, 0))")
                .setParameter("email", bookingUser.email())
                .getResultList();
        BookingUserEntity existing = entityManager.createQuery(
                        "select u from BookingUserEntity u where u.email = :email", BookingUserEntity.class)
                .setParameter("email", bookingUser.email()).getResultStream().findFirst().orElse(null);
        if (existing != null) return existing;

        BookingUserEntity created = new BookingUserEntity(
                bookingUser.id(), bookingUser.name(), bookingUser.email());
        entityManager.persist(created);
        return created;
    }
}
