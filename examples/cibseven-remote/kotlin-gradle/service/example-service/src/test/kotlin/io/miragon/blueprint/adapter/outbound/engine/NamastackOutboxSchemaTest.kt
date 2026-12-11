package io.miragon.blueprint.adapter.outbound.engine

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class NamastackOutboxSchemaTest {

    @Test
    fun `the Postgres schema of namastack-outbox still matches the snapshot V1__init_sql is based on`() {
        val librarySchema = readClasspathResource("schema/postgres/outbox-tables.sql")
        val snapshotSchema = readClasspathResource("namastack/outbox-tables.postgres.sql")

        assertThat(librarySchema)
            .withFailMessage(
                "namastack-outbox changed its Postgres schema: carry the difference into " +
                    "src/main/resources/db/migration, then update src/test/resources/namastack/outbox-tables.postgres.sql",
            )
            .isEqualTo(snapshotSchema)
    }

    private fun readClasspathResource(path: String): String =
        checkNotNull(javaClass.classLoader.getResource(path)) { "Classpath resource $path not found" }.readText()
}
