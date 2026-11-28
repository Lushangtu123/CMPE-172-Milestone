package com.example.tutorconnect;

import static org.assertj.core.api.Assertions.assertThat;

import org.flywaydb.core.Flyway;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

/**
 * The deployed database was created before Flyway, by the old schema scripts. Upgrading must
 * keep every row and only add Flyway's history table and the new index.
 */
class LegacyDatabaseMigrationTests {
  @Test
  void existingDatabaseIsBaselinedWithoutLosingData() {
    var dataSource = new JdbcDataSource();
    dataSource.setURL("jdbc:h2:mem:legacy_upgrade;MODE=MySQL;DB_CLOSE_DELAY=-1");
    dataSource.setUser("sa");
    var jdbc = new JdbcTemplate(dataSource);
    jdbc.execute("SET TIME ZONE 'UTC'");

    // Recreate the pre-Flyway state: old schema scripts plus existing rows.
    new ResourceDatabasePopulator(
            new ClassPathResource("schema-h2.sql"),
            new ClassPathResource("notification-schema.sql"),
            new ClassPathResource("ai-chat-schema.sql"),
            new ClassPathResource("seed.sql"))
        .execute(dataSource);
    long users = jdbc.queryForObject("SELECT COUNT(*) FROM users", Long.class);
    long slots = jdbc.queryForObject("SELECT COUNT(*) FROM availability_slots", Long.class);
    long appointments = jdbc.queryForObject("SELECT COUNT(*) FROM appointments", Long.class);

    var result =
        Flyway.configure()
            .dataSource(dataSource)
            .locations("classpath:db/migration/h2")
            .baselineOnMigrate(true)
            .baselineVersion("0")
            .load()
            .migrate();

    assertThat(result.success).isTrue();
    // Every migration (V1 onwards) ran on top of the version-0 baseline.
    assertThat(result.migrationsExecuted).isGreaterThanOrEqualTo(3);
    assertThat(result.targetSchemaVersion).isEqualTo(String.valueOf(result.migrationsExecuted));
    assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM users", Long.class)).isEqualTo(users);
    assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM availability_slots", Long.class))
        .isEqualTo(slots);
    assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM appointments", Long.class))
        .isEqualTo(appointments);
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM INFORMATION_SCHEMA.INDEXES WHERE INDEX_NAME ="
                    + " 'IDX_SLOTS_ACTIVE_START'",
                Long.class))
        .isPositive();
    assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM shedlock", Long.class)).isZero();
  }
}
