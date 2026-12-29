package com.classroombooking.application.equipment;

import com.classroombooking.domain.model.Equipment;
import com.classroombooking.domain.repository.EquipmentCatalogRepository;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

/** Registers names compatible with existing comma-separated equipment selection. */
public final class EquipmentCatalogService {
    private final EquipmentCatalogRepository catalog;

    public EquipmentCatalogService(EquipmentCatalogRepository catalog) {
        this.catalog = Objects.requireNonNull(catalog);
    }

    public Equipment create(String name) {
        if (name == null || name.isBlank()) throw new IllegalArgumentException("Equipment name must not be blank.");
        String normalized = name.strip().toUpperCase(Locale.ROOT);
        if (normalized.length() > 100) throw new IllegalArgumentException("Equipment name must be at most 100 characters.");
        if (normalized.contains(",") || name.codePoints().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("Equipment name must not contain commas or control characters.");
        }
        return catalog.create(new Equipment(UUID.randomUUID(), normalized));
    }
}
