package com.classroombooking.application.equipment;

import com.classroombooking.domain.model.Equipment;
import com.classroombooking.domain.repository.EquipmentCatalogRepository;
import java.util.Locale;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class EquipmentCatalogServiceTest {
    final EquipmentCatalogRepository repository = mock(EquipmentCatalogRepository.class);
    final EquipmentCatalogService service = new EquipmentCatalogService(repository);

    @Test void createsCanonicalNameIndependentOfServerLocale() {
        when(repository.create(any())).thenAnswer(call -> call.getArgument(0));
        Locale previous = Locale.getDefault();
        try {
            Locale.setDefault(Locale.forLanguageTag("tr-TR"));
            Equipment created = service.create("  Video conferencing  ");
            assertNotNull(created.id());
            assertEquals("VIDEO CONFERENCING", created.name());
            verify(repository).create(created);
        } finally { Locale.setDefault(previous); }
    }

    @Test void rejectsNamesThatCannotBeSelectedOrStored() {
        for (String invalid : new String[]{null, "", "  ", "x".repeat(101), "ß".repeat(51),
                "Projector, Camera", "Video\nconference", "Video\tconference", "Camera\u0000"}) {
            assertThrows(IllegalArgumentException.class, () -> service.create(invalid));
        }
        verifyNoInteractions(repository);
    }

    @Test void acceptsMaximumLengthAndPreservesDuplicateErrors() {
        when(repository.create(any())).thenAnswer(call -> call.getArgument(0));
        assertEquals(100, service.create("x".repeat(100)).name().length());
        when(repository.create(any())).thenThrow(new EquipmentAlreadyExistsException());
        assertThrows(EquipmentAlreadyExistsException.class, () -> service.create("Camera"));
    }
}
