package com.farmaciamaya.service;

import com.farmaciamaya.db.Database;
import com.farmaciamaya.model.Role;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BackupServiceTest {

    @TempDir
    Path temp;

    @Test
    void backupIsACompleteDatabase() {
        try (Database db = Database.open(temp.resolve("farmacia.db"))) {
            new UserService(db).createUser("admin", "Admin", "secreto123", Role.ADMIN);
            Path backup = new BackupService(db, temp.resolve("respaldos"), 5).backupNow();

            assertTrue(Files.exists(backup));
            try (Database restored = Database.open(backup)) {
                assertTrue(new UserService(restored).authenticate("admin", "secreto123").isPresent(),
                        "el respaldo debe poder abrirse y contener los datos");
            }
        }
    }

    @Test
    void keepsOnlyTheNewestBackups() {
        try (Database db = Database.open(temp.resolve("farmacia.db"))) {
            Instant start = Instant.parse("2026-12-01T10:00:00Z");
            for (int i = 0; i < 5; i++) {
                Clock clock = Clock.fixed(start.plus(Duration.ofDays(i)), ZoneId.of("UTC"));
                new BackupService(db, temp.resolve("respaldos"), 3, clock).backupNow();
            }
            List<Path> backups = new BackupService(db, temp.resolve("respaldos"), 3).listBackups();
            assertEquals(3, backups.size());
            assertEquals("farmacia-20261205-100000.db", backups.getFirst().getFileName().toString());
            assertEquals("farmacia-20261203-100000.db", backups.getLast().getFileName().toString());
        }
    }

    @Test
    void skipsBackupWhenTheLastOneIsRecent() {
        try (Database db = Database.open(temp.resolve("farmacia.db"))) {
            BackupService backups = new BackupService(db, temp.resolve("respaldos"), 5);
            assertTrue(backups.backupIfOlderThan(Duration.ofHours(12)).isPresent(), "sin respaldos previos, respalda");
            assertTrue(backups.backupIfOlderThan(Duration.ofHours(12)).isEmpty(), "el último es reciente");
            assertEquals(1, backups.listBackups().size());
        }
    }
}
