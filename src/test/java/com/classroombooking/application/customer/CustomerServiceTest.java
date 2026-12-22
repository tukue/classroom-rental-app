package com.classroombooking.application.customer;

import com.classroombooking.domain.model.CompanyCustomer;
import com.classroombooking.domain.model.Customer;
import com.classroombooking.domain.model.IndividualCustomer;
import com.classroombooking.domain.repository.CustomerRepository;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CustomerServiceTest {
    @Test
    void registersCompanyAndIndividualCustomersAndTrimsInput() {
        CustomerService service = new CustomerService(new TestCustomers());

        Customer company = service.registerCompany(" Acme Ltd ", " sales@acme.test ");
        Customer individual = service.registerIndividual(" Alex Customer ", " alex.customer@example.test ");

        assertInstanceOf(CompanyCustomer.class, company);
        assertEquals("Acme Ltd", company.name());
        assertEquals("sales@acme.test", company.email());
        assertInstanceOf(IndividualCustomer.class, individual);
        assertEquals("Alex Customer", individual.name());
        assertEquals(2, service.findAllCustomers().size());
    }

    @Test
    void rejectsBlankCustomerNameAndEmail() {
        CustomerService service = new CustomerService(new TestCustomers());

        assertThrows(IllegalArgumentException.class,
                () -> service.registerCompany("  ", "company@example.test"));
        assertThrows(IllegalArgumentException.class,
                () -> service.registerIndividual("Customer", " "));
    }

    @Test
    void updatesCustomerTypeAndDetailsWithoutChangingItsIdentityOrNumber() {
        TestCustomers customers = new TestCustomers();
        UUID id = UUID.randomUUID();
        customers.customers.add(new IndividualCustomer(id, "Old name", "old@example.test", 42));
        CustomerService service = new CustomerService(customers);

        Customer updated = service.update(id, "COMPANY", " Acme ", " sales@acme.test ");

        assertInstanceOf(CompanyCustomer.class, updated);
        assertEquals(id, updated.id());
        assertEquals("Acme", updated.name());
        assertEquals("sales@acme.test", updated.email());
        assertEquals(42, updated.customerNumber());
    }

    @Test
    void updateRejectsMissingCustomerInvalidTypeAndBlankDetails() {
        TestCustomers customers = new TestCustomers();
        UUID id = UUID.randomUUID();
        customers.customers.add(new IndividualCustomer(id, "Alice", "alice@example.test", 9));
        CustomerService service = new CustomerService(customers);

        assertThrows(IllegalArgumentException.class,
                () -> service.update(UUID.randomUUID(), "INDIVIDUAL", "Alice", "alice@example.test"));
        assertThrows(IllegalArgumentException.class,
                () -> service.update(id, "ROBOT", "Alice", "alice@example.test"));
        assertThrows(IllegalArgumentException.class,
                () -> service.update(id, "INDIVIDUAL", " ", "alice@example.test"));
        assertThrows(IllegalArgumentException.class,
                () -> service.update(id, "COMPANY", "Acme", " "));
    }

    @Test
    void deletesCustomerThroughRepository() {
        TestCustomers customers = new TestCustomers();
        UUID id = UUID.randomUUID();
        customers.customers.add(new IndividualCustomer(id, "Alice", "alice@example.test", 9));

        new CustomerService(customers).delete(id);

        assertEquals(List.of(), customers.findAll());
    }

    private static final class TestCustomers implements CustomerRepository {
        private final List<Customer> customers = new ArrayList<>();

        @Override
        public Customer save(Customer customer) {
            customers.add(customer);
            return customer;
        }

        @Override
        public Optional<Customer> findById(UUID customerId) {
            return customers.stream().filter(customer -> customer.id().equals(customerId)).findFirst();
        }

        @Override
        public List<Customer> findAll() {
            return List.copyOf(customers);
        }

        @Override
        public void update(Customer customer) {
            Customer previous = findById(customer.id()).orElseThrow();
            customer = switch (customer) {
                case CompanyCustomer company -> new CompanyCustomer(
                        company.id(), company.name(), company.email(), previous.customerNumber());
                case IndividualCustomer individual -> new IndividualCustomer(
                        individual.id(), individual.name(), individual.email(), previous.customerNumber());
            };
            deleteById(customer.id());
            customers.add(customer);
        }

        @Override
        public void deleteById(UUID customerId) {
            customers.removeIf(customer -> customer.id().equals(customerId));
        }
    }
}
