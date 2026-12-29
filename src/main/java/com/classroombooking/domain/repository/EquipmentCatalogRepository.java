package com.classroombooking.domain.repository;

import com.classroombooking.domain.model.Equipment;

/** Web catalog creation port; console equipment persistence remains read-only. */
public interface EquipmentCatalogRepository {
    Equipment create(Equipment equipment);
}
