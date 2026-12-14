package com.classroombooking.infrastructure.database;

import com.classroombooking.application.customer.CustomerService;
import com.classroombooking.domain.model.Customer;
import com.classroombooking.domain.model.IndividualCustomer;
import com.classroombooking.infrastructure.persistence.JdbcCustomerRepository;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@EnabledIfSystemProperty(named = "db.integration", matches = "true")
class CustomerNumberIntegrationTest {
    private final ConnectionFactory database = DatabaseManager.getInstance();
    private final JdbcCustomerRepository repository = new JdbcCustomerRepository(database);
    private final CustomerService service = new CustomerService(repository);

    @BeforeEach
    void initialize() throws Exception {
        new DatabaseInitializer(database).initialize(false);
    }

    @Test
    void registrationRenameDeletionAndRestartKeepCustomerNumbers() throws Exception {
        List<Customer> created = new ArrayList<>();
        try {
            Customer zoe = service.registerIndividual("Zoe", email());
            created.add(zoe);
            Customer aaron = service.registerCompany("Aaron", email());
            created.add(aaron);
            assertTrue(zoe.customerNumber() > 0);
            assertEquals(zoe.customerNumber() + 1, aaron.customerNumber());

            // Renaming to sort before Aaron cannot change the persisted number.
            repository.update(new IndividualCustomer(zoe.id(), "Aardvark", zoe.email()));
            assertEquals(zoe.customerNumber(), repository.findById(zoe.id()).orElseThrow().customerNumber());
            assertEquals(aaron.customerNumber(), repository.findById(aaron.id()).orElseThrow().customerNumber());

            repository.deleteById(aaron.id());
            created.remove(aaron);
            Customer next = service.registerIndividual("Next", email());
            created.add(next);
            assertTrue(next.customerNumber() > aaron.customerNumber(), "Deleted numbers must not be reused");

            new DatabaseInitializer(database).initialize(false);
            var restarted = new JdbcCustomerRepository(database);
            assertEquals(zoe.customerNumber(), restarted.findById(zoe.id()).orElseThrow().customerNumber());
            assertEquals(next.customerNumber(), restarted.findById(next.id()).orElseThrow().customerNumber());
        } finally {
            for (Customer customer : created) repository.deleteById(customer.id());
        }
    }

    @Test
    void simultaneousRegistrationsReceiveDistinctNumbers() throws Exception {
        List<Customer> created = new ArrayList<>();
        var start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(4)) {
            List<Future<Customer>> pending = new ArrayList<>();
            for (int i = 0; i < 8; i++) {
                pending.add(executor.submit(() -> {
                    if (!start.await(10, TimeUnit.SECONDS)) throw new IllegalStateException("Start timed out");
                    return service.registerIndividual("Concurrent Customer", email());
                }));
            }
            start.countDown();
            for (var registration : pending) created.add(registration.get(20, TimeUnit.SECONDS));
            assertEquals(8, new HashSet<>(created.stream().map(Customer::customerNumber).toList()).size());
            for (var customer : created) {
                assertTrue(customer.customerNumber() > 0);
                assertEquals(customer.customerNumber(),
                        repository.findById(customer.id()).orElseThrow().customerNumber());
            }
        } finally {
            for (Customer customer : created) repository.deleteById(customer.id());
        }
    }

    private String email() {
        return "customer-number-" + UUID.randomUUID() + "@example.test";
    }
}
