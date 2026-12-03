package com.farmaciamaya.service;

import com.farmaciamaya.db.Database;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Statement;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * Copias de seguridad de la base de datos. Cada copia es un archivo SQLite completo y consistente
 * (se genera con VACUUM INTO, así que es segura aunque la app esté en uso).
 * Para restaurar: cierra la app y copia el respaldo sobre farmacia.db.
 */
public final class BackupService {

    private static final String PREFIX = "farmacia-";
    private static final String SUFFIX = ".db";
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    private final Database db;
    private final Path directory;
    private final int keep;
    private final Clock clock;

    public BackupService(Database db, Path directory, int keep) {
        this(db, directory, keep, Clock.systemDefaultZone());
    }

    public BackupService(Database db, Path directory, int keep, Clock clock) {
        if (keep < 1) {
            throw new IllegalArgumentException("keep debe ser al menos 1");
        }
        this.db = db;
        this.directory = directory;
        this.keep = keep;
        this.clock = clock;
    }

    public Path directory() {
        return directory;
    }

    /** Crea un respaldo ahora y borra los más antiguos que excedan el límite. */
    public Path backupNow() {
        try {
            Files.createDirectories(directory);
        } catch (IOException e) {
            throw new UncheckedIOException("No se pudo crear la carpeta de respaldos " + directory, e);
        }
        Path target = uniqueTarget();
        String literal = target.toAbsolutePath().toString().replace("'", "''");
        db.query(c -> {
            try (Statement s = c.createStatement()) {
                s.execute("VACUUM INTO '" + literal + "'");
            }
            return null;
        });
        prune();
        return target;
    }

    /** Respalda solo si el último respaldo tiene más de {@code maxAge} (o si no hay ninguno). */
    public Optional<Path> backupIfOlderThan(Duration maxAge) {
        Optional<Instant> last = lastBackupTime();
        if (last.isPresent() && Duration.between(last.get(), clock.instant()).compareTo(maxAge) < 0) {
            return Optional.empty();
        }
        return Optional.of(backupNow());
    }

    public List<Path> listBackups() {
        if (!Files.isDirectory(directory)) {
            return List.of();
        }
        try (Stream<Path> files = Files.list(directory)) {
            return files
                    .filter(p -> {
                        String name = p.getFileName().toString();
                        return name.startsWith(PREFIX) && name.endsWith(SUFFIX);
                    })
                    .sorted(Comparator.comparing((Path p) -> p.getFileName().toString()).reversed())
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException("No se pudo leer la carpeta de respaldos", e);
        }
    }

    public Optional<Instant> lastBackupTime() {
        List<Path> backups = listBackups();
        if (backups.isEmpty()) {
            return Optional.empty();
        }
        try {
            return Optional.of(Files.getLastModifiedTime(backups.getFirst()).toInstant());
        } catch (IOException e) {
            return Optional.empty();
        }
    }

    private Path uniqueTarget() {
        String stamp = LocalDateTime.now(clock).format(STAMP);
        Path target = directory.resolve(PREFIX + stamp + SUFFIX);
        for (int i = 2; Files.exists(target); i++) {
            target = directory.resolve(PREFIX + stamp + "-" + i + SUFFIX);
        }
        return target;
    }

    private void prune() {
        List<Path> backups = listBackups();
        for (Path old : backups.subList(Math.min(keep, backups.size()), backups.size())) {
            try {
                Files.deleteIfExists(old);
            } catch (IOException e) {
                // No es grave: se volverá a intentar en el próximo respaldo
            }
        }
    }
}
