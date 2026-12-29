package com.classroombooking.web;

import com.classroombooking.application.classroom.ClassroomService;
import com.classroombooking.application.equipment.*;
import com.classroombooking.application.persistence.PersistenceException;
import com.classroombooking.application.roomsearch.*;
import com.classroombooking.domain.model.Equipment;
import com.classroombooking.domain.repository.*;
import com.classroombooking.infrastructure.database.ConnectionFactory;
import com.classroombooking.infrastructure.persistence.JdbcEquipmentRepository;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(named = "db.integration", matches = "true")
@SpringBootTest(properties = "app.database.seed-demo=false")
class EquipmentCatalogIntegrationTest {
    @Autowired EquipmentCatalogService catalog;
    @Autowired EquipmentCatalogRepository writes;
    @Autowired EquipmentRepository equipment;
    @Autowired ClassroomService classrooms;
    @Autowired RoomRequirementsFactory requirements;
    @Autowired RoomSearchService search;
    @Autowired ConnectionFactory connections;
    @Autowired JdbcTemplate jdbc;
    final String suffix = UUID.randomUUID().toString().toUpperCase(Locale.ROOT);
    final List<UUID> rooms = new ArrayList<>();

    @AfterEach void cleanup() {
        for (UUID room : rooms) jdbc.update("DELETE FROM classrooms WHERE classroom_id = ?", room);
        jdbc.update("DELETE FROM equipment WHERE upper(name) LIKE ?", "%" + suffix + "%");
    }

    @Test void newTypePersistsAndCanBeAssignedAndUsedForRoomSearch() {
        var created = catalog.create(" Camera " + suffix + " ");
        assertEquals("CAMERA " + suffix, created.name());
        assertTrue(equipment.findAll().contains(created));
        assertTrue(new JdbcEquipmentRepository(connections).findAll().contains(created));
        var room = classrooms.create("Catalog " + suffix, 10, List.of(created.name().toLowerCase(Locale.ROOT)), false);
        rooms.add(room.id());
        var requested = requirements.create(1, created.name().toLowerCase(Locale.ROOT), false);
        var start = OffsetDateTime.now(ZoneOffset.UTC).plusDays(1);
        assertEquals(List.of(room), search.findAvailableRooms(requested, start, start.plusHours(1)));
    }

    @Test void mixedCaseLegacyNameCannotBeRegisteredAgain() {
        jdbc.update("INSERT INTO equipment(equipment_id, name) VALUES (?, ?)", UUID.randomUUID(), " Camera " + suffix + " ");
        assertThrows(EquipmentAlreadyExistsException.class, () -> catalog.create("camera " + suffix));
        assertEquals(1, count());
    }

    @Test void concurrentCaseVariantsHaveOneWinner() throws Exception {
        var go = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var first = pool.submit(() -> createAfter(go, "camera " + suffix));
            var second = pool.submit(() -> createAfter(go, " CAMERA " + suffix + " "));
            go.countDown();
            assertNotEquals(first.get(20, TimeUnit.SECONDS), second.get(20, TimeUnit.SECONDS));
            assertEquals(1, count());
        }
    }

    private boolean createAfter(CountDownLatch go, String name) throws InterruptedException {
        go.await();
        try { catalog.create(name); return true; }
        catch (EquipmentAlreadyExistsException expected) { return false; }
    }

    @Test void uniqueConstraintFailuresAreConflictsAndDoNotAlterExistingEntry() {
        var created = catalog.create("CAMERA " + suffix);
        assertThrows(EquipmentAlreadyExistsException.class,
                () -> writes.create(new Equipment(created.id(), "OTHER " + suffix)));
        assertEquals(1, count());
        assertTrue(equipment.findAll().contains(created));
    }

    @Test void unexpectedDatabaseFailuresAreWrappedSafelyAndRolledBack() {
        var failure = assertThrows(PersistenceException.class,
                () -> writes.create(new Equipment(UUID.randomUUID(), "X".repeat(101) + suffix)));
        assertEquals("Equipment could not be saved. Please try again.", failure.getMessage());
        assertEquals(0, count());
    }

    private int count() {
        return jdbc.queryForObject("SELECT count(*) FROM equipment WHERE upper(name) LIKE ?", Integer.class, "%" + suffix + "%");
    }
}
