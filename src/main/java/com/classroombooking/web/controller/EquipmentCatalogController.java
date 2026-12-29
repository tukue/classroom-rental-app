package com.classroombooking.web.controller;

import com.classroombooking.application.equipment.EquipmentCatalogService;
import com.classroombooking.web.dto.Responses.EquipmentResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/equipment")
public class EquipmentCatalogController {
    private final EquipmentCatalogService catalog;

    public EquipmentCatalogController(EquipmentCatalogService catalog) { this.catalog = catalog; }

    public record CreateEquipmentRequest(
            @NotBlank(message = "Equipment name must not be blank.")
            @Size(max = 100, message = "Equipment name must be at most 100 characters.") String name) { }

    @PostMapping @ResponseStatus(HttpStatus.CREATED)
    public EquipmentResponse create(@Valid @RequestBody CreateEquipmentRequest request) {
        return EquipmentResponse.from(catalog.create(request.name()));
    }
}
