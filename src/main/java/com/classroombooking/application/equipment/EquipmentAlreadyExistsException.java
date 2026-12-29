package com.classroombooking.application.equipment;

public final class EquipmentAlreadyExistsException extends RuntimeException {
    public EquipmentAlreadyExistsException() { super("An equipment type with that name already exists."); }
}
