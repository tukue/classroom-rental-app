package com.classroombooking.web.controller;

import com.classroombooking.application.customer.CustomerService;
import com.classroombooking.domain.model.Customer;
import com.classroombooking.web.dto.Dtos.RegisterCustomerRequest;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** REST endpoints for customer registration and listing. */
@RestController
@RequestMapping("/api/customers")
public class CustomerController {

    private final CustomerService customerService;

    public CustomerController(CustomerService customerService) {
        this.customerService = customerService;
    }

    @GetMapping
    public List<Map<String, Object>> list() {
        return customerService.findAllCustomers().stream()
                .map(CustomerController::toMap)
                .toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> register(@Valid @RequestBody RegisterCustomerRequest request) {
        Customer customer = switch (request.type() == null ? "" : request.type().toUpperCase(Locale.ROOT)) {
            case "COMPANY" -> customerService.registerCompany(request.name(), request.email());
            case "INDIVIDUAL" -> customerService.registerIndividual(request.name(), request.email());
            default -> throw new IllegalArgumentException("type must be COMPANY or INDIVIDUAL.");
        };
        return toMap(customer);
    }

    private static Map<String, Object> toMap(Customer customer) {
        return Map.of(
                "id", customer.id(),
                "type", customer.getClass().getSimpleName().replace("Customer", "").toUpperCase(),
                "name", customer.name(),
                "email", customer.email());
    }
}
