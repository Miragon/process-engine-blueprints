package io.miragon.blueprint

import dev.bpmcrafters.processengine.worker.idempotency.TaskLogEntry
import org.assertj.core.api.Assertions.assertThat
import org.hibernate.boot.MetadataSources
import org.hibernate.boot.registry.StandardServiceRegistryBuilder
import org.hibernate.cfg.AvailableSettings
import org.hibernate.dialect.PostgreSQLDialect
import org.hibernate.tool.schema.spi.SchemaManagementToolCoordinator
import org.junit.jupiter.api.Test
import java.nio.file.Files

class TaskLogEntrySchemaTest {

    @Test
    fun `the Postgres schema of the idempotency registry still matches the snapshot V1__init_sql is based on`() {
        val snapshotSchema = readClasspathResource("process-engine-worker/task-log-entry.postgres.sql")

        assertThat(postgresSchemaOfTheLibraryEntity())
            .describedAs(
                "process-engine-worker changed its TaskLogEntry entity: carry the difference into " +
                    "src/main/resources/db/migration, then update " +
                    "src/test/resources/process-engine-worker/task-log-entry.postgres.sql",
            )
            .isEqualTo(snapshotSchema)
    }

    private fun postgresSchemaOfTheLibraryEntity(): String {
        val script = Files.createTempFile("task-log-entry", ".sql")
        val settings = mapOf(
            AvailableSettings.DIALECT to PostgreSQLDialect::class.java.name,
            AvailableSettings.ALLOW_METADATA_ON_BOOT to false,
            AvailableSettings.JAKARTA_HBM2DDL_SCRIPTS_ACTION to "create",
            AvailableSettings.JAKARTA_HBM2DDL_SCRIPTS_CREATE_TARGET to script.toString(),
            AvailableSettings.HBM2DDL_DELIMITER to ";",
            AvailableSettings.FORMAT_SQL to true,
        )
        val registry = StandardServiceRegistryBuilder().applySettings(settings).build()
        try {
            val metadata = MetadataSources(registry).addAnnotatedClass(TaskLogEntry::class.java).buildMetadata()
            SchemaManagementToolCoordinator.process(metadata, registry, settings) { }
            return Files.readString(script)
        } finally {
            StandardServiceRegistryBuilder.destroy(registry)
            Files.delete(script)
        }
    }

    private fun readClasspathResource(path: String): String =
        checkNotNull(javaClass.classLoader.getResource(path)) { "Classpath resource $path not found" }.readText()
}
