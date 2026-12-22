package com.classroombooking.infrastructure.persistence.jpa;

import com.classroombooking.domain.model.BookingUser;
import com.classroombooking.domain.repository.BookingUserRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class JpaBookingUserRepository implements BookingUserRepository {
    @PersistenceContext private EntityManager entityManager;

    @Override
    @Transactional
    public BookingUser save(BookingUser bookingUser) {
        BookingUserEntity entity = new BookingUserEntity(bookingUser.id(), bookingUser.name(), bookingUser.email());
        entityManager.persist(entity);
        entityManager.flush();
        return JpaMappings.bookingUser(entity);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<BookingUser> findById(UUID bookingUserId) {
        return Optional.ofNullable(entityManager.find(BookingUserEntity.class, bookingUserId))
                .map(JpaMappings::bookingUser);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<BookingUser> findByEmail(String email) {
        return entityManager.createQuery("select u from BookingUserEntity u where u.email = :email",
                        BookingUserEntity.class).setParameter("email", email)
                .getResultStream().findFirst().map(JpaMappings::bookingUser);
    }
}
