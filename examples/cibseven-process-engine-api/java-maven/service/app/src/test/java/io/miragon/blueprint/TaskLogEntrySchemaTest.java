package io.miragon.blueprint;

import static org.assertj.core.api.Assertions.assertThat;

import dev.bpmcrafters.processengine.worker.idempotency.TaskLogEntry;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Objects;
import org.hibernate.boot.Metadata;
import org.hibernate.boot.MetadataSources;
import org.hibernate.boot.registry.StandardServiceRegistry;
import org.hibernate.boot.registry.StandardServiceRegistryBuilder;
import org.hibernate.cfg.AvailableSettings;
import org.hibernate.dialect.PostgreSQLDialect;
import org.hibernate.tool.schema.spi.SchemaManagementToolCoordinator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class TaskLogEntrySchemaTest {

    @Test
    @DisplayName("the Postgres schema of the idempotency registry still matches the snapshot V1__init_sql is based on")
    void thePostgresSchemaOfTheIdempotencyRegistryStillMatchesTheSnapshot() throws IOException {
        String snapshotSchema = readClasspathResource("process-engine-worker/task-log-entry.postgres.sql");

        assertThat(postgresSchemaOfTheLibraryEntity())
                .describedAs("process-engine-worker changed its TaskLogEntry entity: carry the difference into "
                        + "src/main/resources/db/migration, then update "
                        + "src/test/resources/process-engine-worker/task-log-entry.postgres.sql")
                .isEqualTo(snapshotSchema);
    }

    private String postgresSchemaOfTheLibraryEntity() throws IOException {
        Path script = Files.createTempFile("task-log-entry", ".sql");
        Map<String, Object> settings = Map.of(
                AvailableSettings.DIALECT, PostgreSQLDialect.class.getName(),
                AvailableSettings.ALLOW_METADATA_ON_BOOT, false,
                AvailableSettings.JAKARTA_HBM2DDL_SCRIPTS_ACTION, "create",
                AvailableSettings.JAKARTA_HBM2DDL_SCRIPTS_CREATE_TARGET, script.toString(),
                AvailableSettings.HBM2DDL_DELIMITER, ";",
                AvailableSettings.FORMAT_SQL, true);
        StandardServiceRegistry registry = new StandardServiceRegistryBuilder().applySettings(settings).build();
        try {
            Metadata metadata = new MetadataSources(registry).addAnnotatedClass(TaskLogEntry.class).buildMetadata();
            SchemaManagementToolCoordinator.process(metadata, registry, settings, action -> { });
            return Files.readString(script);
        } finally {
            StandardServiceRegistryBuilder.destroy(registry);
            Files.delete(script);
        }
    }

    private String readClasspathResource(String path) throws IOException {
        try (InputStream stream = Objects.requireNonNull(
                getClass().getClassLoader().getResourceAsStream(path), "Classpath resource " + path + " not found")) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
