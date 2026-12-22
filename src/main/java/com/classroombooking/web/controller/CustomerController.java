package com.classroombooking.web.controller;

import com.classroombooking.application.customer.CustomerService;
import com.classroombooking.domain.model.Customer;
import com.classroombooking.web.dto.Dtos.RegisterCustomerRequest;
import java.util.List;
import com.classroombooking.web.dto.Responses.CustomerResponse;
import java.util.Locale;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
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
    public List<CustomerResponse> list() {
        return customerService.findAllCustomers().stream()
                .map(CustomerResponse::from)
                .toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CustomerResponse register(@Valid @RequestBody RegisterCustomerRequest request) {
        Customer customer = switch (request.type() == null ? "" : request.type().toUpperCase(Locale.ROOT)) {
            case "COMPANY" -> customerService.registerCompany(request.name(), request.email());
            case "INDIVIDUAL" -> customerService.registerIndividual(request.name(), request.email());
            default -> throw new IllegalArgumentException("type must be COMPANY or INDIVIDUAL.");
        };
        return CustomerResponse.from(customer);
    }

    @PutMapping("/{id}")
    public CustomerResponse update(@PathVariable java.util.UUID id,
                                   @Valid @RequestBody RegisterCustomerRequest request) {
        return CustomerResponse.from(customerService.update(id, request.type(), request.name(), request.email()));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable java.util.UUID id) {
        customerService.delete(id);
    }

}
