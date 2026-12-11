package io.miragon.blueprint.adapter.outbound.engine;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import org.junit.jupiter.api.Test;

class NamastackOutboxSchemaTest {

    @Test
    void the_Postgres_schema_of_namastack_outbox_still_matches_the_snapshot_V1__init_sql_is_based_on() throws IOException {
        String librarySchema = readClasspathResource("schema/postgres/outbox-tables.sql");
        String snapshotSchema = readClasspathResource("namastack/outbox-tables.postgres.sql");

        assertThat(librarySchema)
                .withFailMessage("namastack-outbox changed its Postgres schema: carry the difference into "
                        + "src/main/resources/db/migration, then update src/test/resources/namastack/outbox-tables.postgres.sql")
                .isEqualTo(snapshotSchema);
    }

    private String readClasspathResource(String path) throws IOException {
        try (InputStream resource = getClass().getClassLoader().getResourceAsStream(path)) {
            return new String(Objects.requireNonNull(resource, "Classpath resource " + path + " not found").readAllBytes(),
                    StandardCharsets.UTF_8);
        }
    }
}
